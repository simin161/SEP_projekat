import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { currentLocation, renderApp } from '../test/renderApp'
import { tokenStore } from './tokenStore'

describe('RequireAuth', () => {
  it('redirects anonymous user to login with next', () => {
    renderApp('/history')

    expect(currentLocation()).toBe('/login?next=%2Fhistory')
    expect(screen.getByRole('heading', { name: 'Prijava' })).toBeInTheDocument()
  })

  it('keeps the query string in next', () => {
    renderApp('/payment/success?paymentId=p1')

    expect(currentLocation()).toBe('/login?next=%2Fpayment%2Fsuccess%3FpaymentId%3Dp1')
  })

  it('shows the page and menu to a logged-in user', () => {
    tokenStore.set('tok', 1800)
    renderApp('/history')

    expect(currentLocation()).toBe('/history')
    expect(screen.getByRole('heading', { name: 'Istorija' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Vozila' })).toBeInTheDocument()
  })

  it('logs out and goes to login', async () => {
    tokenStore.set('tok', 1800)
    renderApp('/sessions')

    await userEvent.setup().click(screen.getByRole('button', { name: 'Odjavi se' }))

    await waitFor(() => expect(currentLocation()).toBe('/login'))
    expect(tokenStore.get()).toBeNull()
  })
})
