import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'
import { tokenStore } from './tokenStore'

async function submitRegistration(password: string) {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Ime i prezime'), 'Pera Perić')
  await user.type(screen.getByLabelText('E-mail'), 'pera@example.com')
  await user.type(screen.getByLabelText('Lozinka'), password)
  await user.click(screen.getByRole('button', { name: 'Registruj se' }))
}

describe('RegisterPage', () => {
  it('registers, logs in and goes to zones', async () => {
    const fetchMock = mockFetch(
      jsonResponse(201, { id: 'u1', email: 'pera@example.com', fullName: 'Pera Perić' }),
      jsonResponse(200, { accessToken: 'tok', tokenType: 'Bearer', expiresIn: 1800 }),
      jsonResponse(200, []),
    )
    renderApp('/register')

    await submitRegistration('lozinka12345')

    await waitFor(() => expect(currentLocation()).toBe('/zones'))
    expect(requestOf(fetchMock, 0)).toMatchObject({
      url: '/api/auth/register',
      method: 'POST',
      body: { email: 'pera@example.com', fullName: 'Pera Perić', password: 'lozinka12345' },
    })
    expect(requestOf(fetchMock, 1)).toMatchObject({
      url: '/api/auth/login',
      body: { email: 'pera@example.com', password: 'lozinka12345' },
    })
    expect(tokenStore.get()).toBe('tok')
  })

  it.each([
    ['too short', 'lozinka1234'],
    ['without a digit', 'samoslovaaaaa'],
    ['without a letter', '123456789012'],
    ['too long', 'a1'.repeat(37)],
  ])('rejects a password %s before sending', async (_case, password) => {
    const fetchMock = mockFetch()
    renderApp('/register')

    await submitRegistration(password)

    expect(
      await screen.findByText('Lozinka mora imati od 12 do 72 znaka, bar jedno slovo i bar jednu cifru.'),
    ).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('shows that the email is taken', async () => {
    mockFetch(problem(409, { detail: 'Email already registered' }))
    renderApp('/register')

    await submitRegistration('lozinka12345')

    expect(await screen.findByText('Nalog sa ovim e-mailom već postoji.')).toBeInTheDocument()
    expect(currentLocation()).toBe('/register')
  })
})
