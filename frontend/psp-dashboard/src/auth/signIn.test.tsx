import { screen, waitFor } from '@testing-library/react'
import userEvent, { type UserEvent } from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'
import { tokenStore } from './tokenStore'

const step = (token: string, next: string) => jsonResponse(200, { token, next })
const me = (role: string) => jsonResponse(200, {
  id: 'u1', email: 'admin@psp.local', role, merchantId: null, scope: 'FULL', mfaEnabled: true,
})

async function signIn(user: UserEvent, password = 'ChangeMe12345') {
  await user.type(screen.getByLabelText('E-mail'), 'admin@psp.local')
  await user.type(screen.getByLabelText('Lozinka'), password)
  await user.click(screen.getByRole('button', { name: 'Prijavi se' }))
}

async function enterCode(user: UserEvent, code = '123456') {
  await user.type(screen.getByLabelText('Kod iz aplikacije'), code)
  await user.click(screen.getByRole('button', { name: 'Potvrdi' }))
}

describe('sign-in flow', () => {
  it('walks a new super admin through password change and MFA setup to the admin home', async () => {
    const fetchMock = mockFetch(
      step('t-password', 'PASSWORD_CHANGE'),
      step('t-setup', 'MFA_SETUP'),
      jsonResponse(200, { secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/PSP:admin?secret=JBSWY3DPEHPK3PXP' }),
      step('t-full', 'FULL'),
      me('SUPER_ADMIN'),
    )
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)
    await waitFor(() => expect(currentLocation()).toBe('/password'))

    await user.type(screen.getByLabelText('Trenutna (privremena) lozinka'), 'ChangeMe12345')
    await user.type(screen.getByLabelText('Nova lozinka'), 'AdminPassword2026')
    await user.type(screen.getByLabelText('Ponovite novu lozinku'), 'AdminPassword2026')
    await user.click(screen.getByRole('button', { name: 'Promeni lozinku' }))
    await waitFor(() => expect(currentLocation()).toBe('/mfa/setup'))

    await user.click(screen.getByRole('button', { name: 'Prikaži QR kod' }))
    expect(await screen.findByTitle('QR kod za aplikaciju za autentifikaciju')).toBeInTheDocument()
    await enterCode(user)

    await waitFor(() => expect(currentLocation()).toBe('/admin/merchants'))
    expect(requestOf(fetchMock, 1)).toMatchObject({
      url: '/api/auth/password',
      body: { currentPassword: 'ChangeMe12345', newPassword: 'AdminPassword2026' },
    })
    expect(requestOf(fetchMock, 1).headers.get('Authorization')).toBe('Bearer t-password')
    expect(requestOf(fetchMock, 3).headers.get('Authorization')).toBe('Bearer t-setup')
    expect(requestOf(fetchMock, 4).headers.get('Authorization')).toBe('Bearer t-full')
    expect(screen.getByRole('link', { name: 'Trgovci' })).toBeInTheDocument()
  })

  it('sends a returning merchant admin through the MFA code to the merchant home', async () => {
    const fetchMock = mockFetch(step('t-pending', 'MFA_PENDING'), step('t-full', 'FULL'), me('MERCHANT_ADMIN'))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user, 'ShopPassword2026')
    await waitFor(() => expect(currentLocation()).toBe('/mfa'))
    await enterCode(user, '654321')

    await waitFor(() => expect(currentLocation()).toBe('/merchant/methods'))
    expect(requestOf(fetchMock, 1)).toMatchObject({ url: '/api/auth/login/mfa', body: { code: '654321' } })
    expect(screen.queryByRole('link', { name: 'Trgovci' })).not.toBeInTheDocument()
  })

  it('shows one generic message for wrong credentials and clears the password', async () => {
    mockFetch(problem(401, { code: 'auth.invalidCredentials' }))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)

    expect(await screen.findByText('Pogrešan e-mail ili lozinka.')).toBeInTheDocument()
    expect(screen.getByLabelText('Lozinka')).toHaveValue('')
    expect(currentLocation()).toBe('/login')
  })

  it('tells a suspended merchant why it cannot sign in', async () => {
    mockFetch(problem(403, { code: 'auth.merchantSuspended' }))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)

    expect(await screen.findByText(/Nalog trgovca je suspendovan/)).toBeInTheDocument()
  })

  it('keeps the session after a wrong or replayed MFA code', async () => {
    mockFetch(step('t-pending', 'MFA_PENDING'), problem(401, { code: 'auth.invalidCode' }))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)
    await waitFor(() => expect(currentLocation()).toBe('/mfa'))
    await enterCode(user)

    expect(await screen.findByText(/Kod nije ispravan ili je već iskorišćen/)).toBeInTheDocument()
    expect(currentLocation()).toBe('/mfa')
    expect(tokenStore.get()).toBe('t-pending')
  })

  it('returns to sign-in with a notice when the session is gone', async () => {
    mockFetch(step('t-pending', 'MFA_PENDING'), problem(401, { code: 'auth.unauthenticated' }))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)
    await waitFor(() => expect(currentLocation()).toBe('/mfa'))
    await enterCode(user)

    await waitFor(() => expect(currentLocation()).toBe('/login'))
    expect(screen.getByText('Sesija je istekla. Prijavite se ponovo.')).toBeInTheDocument()
    expect(tokenStore.get()).toBeNull()
  })

  it('keeps every credential out of browser storage', async () => {
    mockFetch(step('t-secret-token', 'MFA_PENDING'))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user, 'ChangeMe12345')
    await waitFor(() => expect(currentLocation()).toBe('/mfa'))

    const stored = [sessionStorage, localStorage]
      .flatMap((storage) => Object.keys(storage).map((key) => storage.getItem(key)))
      .join(' ') + document.cookie
    expect(stored).not.toContain('t-secret-token')
    expect(stored).not.toContain('ChangeMe12345')
  })
})

describe('route guards', () => {
  it.each(['/admin/merchants', '/merchant/methods', '/password', '/mfa/setup', '/mfa', '/'])(
    'sends a signed-out visitor from %s to sign-in',
    (path) => {
      renderApp(path)
      expect(currentLocation()).toBe('/login')
    },
  )

  it('sends a user who is halfway through sign-in back to their step', async () => {
    mockFetch(step('t-password', 'PASSWORD_CHANGE'))
    const user = userEvent.setup()
    renderApp('/login')

    await signIn(user)
    await waitFor(() => expect(currentLocation()).toBe('/password'))
    await user.click(screen.getByRole('link', { name: 'PSP' }))

    expect(currentLocation()).toBe('/password')
  })
})
