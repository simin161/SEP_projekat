import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect } from 'vitest'
import { jsonResponse, type RouteReply } from './fetchMock'
import { currentLocation, renderApp } from './renderApp'

export const signInRoutes = (role: 'SUPER_ADMIN' | 'MERCHANT_ADMIN'): Record<string, RouteReply> => ({
  'POST /api/auth/login': () => jsonResponse(200, { token: 't-full', next: 'FULL' }),
  'GET /api/auth/me': () => jsonResponse(200, {
    id: 'u1',
    email: role === 'SUPER_ADMIN' ? 'admin@psp.local' : 'shop@example.com',
    role,
    merchantId: role === 'SUPER_ADMIN' ? null : 'm1',
    scope: 'FULL',
    mfaEnabled: true,
  }),
})

export async function renderSignedIn(home: string) {
  const user = userEvent.setup()
  renderApp('/login')
  await user.type(screen.getByLabelText('E-mail'), 'admin@psp.local')
  await user.type(screen.getByLabelText('Lozinka'), 'AdminPassword2026')
  await user.click(screen.getByRole('button', { name: 'Prijavi se' }))
  await waitFor(() => expect(currentLocation()).toBe(home))
  return user
}
