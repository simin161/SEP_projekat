import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'
import { A1, G1, Z1 } from '../test/zoneFixtures'

describe('ZonesPage', () => {
  it('has a button on each zone that leads to parking in that zone', async () => {
    mockFetch(jsonResponse(200, [Z1, G1]))
    renderApp('/zones')

    const garage = await screen.findByRole('region', { name: 'Garaža Spens' })
    expect(within(garage).getByRole('link', { name: 'Izaberi zonu' }))
      .toHaveAttribute('href', `/park/${G1.id}`)
  })

  it('asks an anonymous visitor to log in before choosing a zone', async () => {
    mockFetch(jsonResponse(200, [G1]))
    renderApp('/zones')

    const garage = await screen.findByRole('region', { name: 'Garaža Spens' })
    await userEvent.setup().click(within(garage).getByRole('link', { name: 'Izaberi zonu' }))

    expect(currentLocation()).toBe(`/login?next=${encodeURIComponent(`/park/${G1.id}`)}`)
  })

  it('shows tariffs, max duration and rules', async () => {
    mockFetch(jsonResponse(200, [Z1, G1, A1]))
    renderApp('/zones')

    const garage = await screen.findByRole('region', { name: 'Garaža Spens' })
    expect(within(garage).getByText('G1')).toBeInTheDocument()
    expect(within(garage).getByText('Sutjeska 2, Novi Sad')).toBeInTheDocument()
    expect(within(garage).getByText('od 60 do 1440 min, korak 60 min')).toBeInTheDocument()
    expect(within(garage).getByText('07:00–22:00: 100,00 RSD/h')).toBeInTheDocument()
    expect(within(garage).getByText('22:00–07:00: 40,00 RSD/h')).toBeInTheDocument()
    expect(within(garage).getByText('do 1440 min, bez ograničenja broja')).toBeInTheDocument()
    expect(within(garage).queryByText('Besplatno')).not.toBeInTheDocument()
  })

  it('shows free hours and currency', async () => {
    mockFetch(jsonResponse(200, [Z1, A1]))
    renderApp('/zones')

    const center = await screen.findByRole('region', { name: 'Ekstra zona – Centar' })
    expect(within(center).getByText('21:00–07:00')).toBeInTheDocument()
    expect(within(center).getByText('nije dozvoljeno')).toBeInTheDocument()

    const airport = screen.getByRole('region', { name: 'Aerodrom – dugo parkiranje' })
    expect(within(airport).getByText('EUR')).toBeInTheDocument()
    expect(within(airport).getByText('ceo dan: 2,50 €/h')).toBeInTheDocument()
  })

  it('loads zones without a token, even when logged in', async () => {
    tokenStore.set('tok', 1800)
    const fetchMock = mockFetch(jsonResponse(200, [Z1]))
    renderApp('/zones')

    await screen.findByRole('region', { name: 'Ekstra zona – Centar' })
    expect(requestOf(fetchMock, 0)).toMatchObject({ url: '/api/zones', method: 'POST', body: { criteria: [] } })
    expect(requestOf(fetchMock, 0).headers.has('Authorization')).toBe(false)
  })

  it('shows loading text first', () => {
    mockFetch(jsonResponse(200, [Z1]))
    renderApp('/zones')

    expect(screen.getByText('Učitavanje…')).toBeInTheDocument()
  })

  it('says when there are no zones', async () => {
    mockFetch(jsonResponse(200, []))
    renderApp('/zones')

    expect(await screen.findByText('Trenutno nema aktivnih zona.')).toBeInTheDocument()
  })

  it('shows an error when loading fails', async () => {
    mockFetch(new TypeError('Failed to fetch'))
    renderApp('/zones')

    expect(await screen.findByText('Server nije dostupan, pokušajte ponovo.')).toBeInTheDocument()
  })

  it('shows the server detail for an unmapped error', async () => {
    mockFetch(problem(500, { detail: 'Unexpected error' }))
    renderApp('/zones')

    expect(await screen.findByText('Unexpected error')).toBeInTheDocument()
  })
})
