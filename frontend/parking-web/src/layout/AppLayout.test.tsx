import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockFetch } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'

describe('AppLayout', () => {
  beforeEach(() => {
    // The zones page loads the zone list.
    mockFetch(jsonResponse(200, []))
  })

  it('lets an anonymous visitor open zones', () => {
    renderApp('/zones')

    expect(currentLocation()).toBe('/zones')
    expect(screen.getByRole('heading', { name: 'Zone' })).toBeInTheDocument()
  })

  it('opens zones as the first page', () => {
    renderApp('/')

    expect(currentLocation()).toBe('/zones')
    expect(screen.getByRole('heading', { name: 'Zone' })).toBeInTheDocument()
  })

  it('opens zones as the first page for a logged-in user too', () => {
    tokenStore.set('tok', 1800)
    renderApp('/')

    expect(currentLocation()).toBe('/zones')
  })

  it('sends an unknown address to zones', () => {
    renderApp('/does-not-exist')

    expect(currentLocation()).toBe('/zones')
  })

  it('shows only the app name, login and register to an anonymous visitor', () => {
    renderApp('/zones')

    const menu = within(screen.getByRole('navigation', { name: 'Glavni meni' }))
    expect(menu.getAllByRole('link').map((link) => link.textContent))
      .toEqual(['Parking Servis', 'Prijava', 'Registracija'])
    expect(menu.queryByRole('button', { name: 'Odjavi se' })).not.toBeInTheDocument()
  })

  it('goes to zones from the app name', async () => {
    renderApp('/login')

    await userEvent.setup().click(screen.getByRole('link', { name: 'Parking Servis' }))

    expect(currentLocation()).toBe('/zones')
  })

  it.each(['/login', '/register'])('shows the same banner on %s', (path) => {
    renderApp(path)

    const menu = within(screen.getByRole('navigation', { name: 'Glavni meni' }))
    expect(menu.getByRole('link', { name: 'Parking Servis' })).toBeInTheDocument()
    expect(menu.getByRole('link', { name: 'Prijava' })).toBeInTheDocument()
    expect(menu.getByRole('link', { name: 'Registracija' })).toBeInTheDocument()
  })

  it('shows the full menu on zones to a logged-in user', () => {
    tokenStore.set('tok', 1800)
    renderApp('/zones')

    const menu = within(screen.getByRole('navigation', { name: 'Glavni meni' }))
    expect(menu.getAllByRole('link').map((link) => link.textContent))
      .toEqual(['Parking Servis', 'Zone', 'Vozila', 'Aktivne sesije', 'Istorija'])
    expect(menu.getByRole('button', { name: 'Odjavi se' })).toBeInTheDocument()
  })

  it('marks the page the user is on, and only that one', () => {
    tokenStore.set('tok', 1800)
    renderApp('/zones')

    const menu = within(screen.getByRole('navigation', { name: 'Glavni meni' }))
    const current = menu.getAllByRole('link').filter((link) => link.getAttribute('aria-current') === 'page')
    expect(current.map((link) => link.textContent)).toEqual(['Zone'])
    expect(current[0]).toHaveClass('active')
  })

  it('puts the app name first and logout last', () => {
    tokenStore.set('tok', 1800)
    renderApp('/zones')

    const items = screen.getByRole('navigation', { name: 'Glavni meni' }).children
    expect(items[0]).toHaveTextContent('Parking Servis')
    expect(items[items.length - 1]).toHaveTextContent('Odjavi se')
  })

  it('keeps the page links together between the app name and logout', () => {
    tokenStore.set('tok', 1800)
    renderApp('/zones')

    const items = screen.getByRole('navigation', { name: 'Glavni meni' }).children
    expect(items).toHaveLength(3)
    expect(within(items[1] as HTMLElement).getAllByRole('link').map((link) => link.textContent))
      .toEqual(['Zone', 'Vozila', 'Aktivne sesije', 'Istorija'])
  })
})
