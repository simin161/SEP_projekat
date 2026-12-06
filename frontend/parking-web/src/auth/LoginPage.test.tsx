import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'
import { tokenStore } from './tokenStore'

const loginOk = () => jsonResponse(200, { accessToken: 'tok', tokenType: 'Bearer', expiresIn: 1800 })
const noZones = () => jsonResponse(200, [])

async function submitLogin(email = 'pera@example.com', password = 'lozinka12345') {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('E-mail'), email)
  await user.type(screen.getByLabelText('Lozinka'), password)
  await user.click(screen.getByRole('button', { name: 'Prijavi se' }))
}

describe('LoginPage', () => {
  it('logs in and goes to next', async () => {
    const fetchMock = mockFetch(loginOk())
    renderApp('/login?next=/history')

    await submitLogin()

    await waitFor(() => expect(currentLocation()).toBe('/history'))
    expect(requestOf(fetchMock, 0)).toMatchObject({
      url: '/api/auth/login',
      method: 'POST',
      body: { email: 'pera@example.com', password: 'lozinka12345' },
    })
    expect(tokenStore.get()).toBe('tok')
  })

  it('goes to zones without next', async () => {
    mockFetch(loginOk(), noZones())
    renderApp('/login')

    await submitLogin()

    await waitFor(() => expect(currentLocation()).toBe('/zones'))
  })

  it('shows server error', async () => {
    mockFetch(problem(401, { detail: 'Bad credentials' }))
    renderApp('/login')

    await submitLogin()

    expect(await screen.findByText('Pogrešan e-mail ili lozinka.')).toBeInTheDocument()
    expect(currentLocation()).toBe('/login')
    expect(tokenStore.get()).toBeNull()
  })

  it('shows network error', async () => {
    mockFetch(new TypeError('Failed to fetch'))
    renderApp('/login')

    await submitLogin()

    expect(await screen.findByText('Server nije dostupan, pokušajte ponovo.')).toBeInTheDocument()
  })

  it('ignores external next', async () => {
    mockFetch(loginOk(), noZones())
    renderApp('/login?next=//evil.com')

    await submitLogin()

    await waitFor(() => expect(currentLocation()).toBe('/zones'))
  })

  it('does not keep the password anywhere but the form', async () => {
    mockFetch(loginOk(), noZones())
    renderApp('/login')

    await submitLogin('pera@example.com', 'lozinka12345')

    await waitFor(() => expect(currentLocation()).toBe('/zones'))
    const stored = Object.keys(sessionStorage).map((key) => sessionStorage.getItem(key)).join(' ')
      + Object.keys(localStorage).map((key) => localStorage.getItem(key)).join(' ')
    expect(stored).not.toContain('lozinka12345')
  })
})
