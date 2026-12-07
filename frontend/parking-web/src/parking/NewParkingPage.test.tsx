import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockRoutes, problem, requestsTo, type RouteReply } from '../test/fetchMock'
import { renderApp } from '../test/renderApp'
import { G1, Z1 } from '../test/zoneFixtures'
import type { Order, Quote } from './types'
import { redirectTo } from './redirect'

vi.mock('./redirect', () => ({ redirectTo: vi.fn() }))

const car = { id: 'v1', plateNumber: 'NS123AB', label: 'Porodični auto' }
const van = { id: 'v2', plateNumber: 'BG456CD', label: null }

const quoteUrl = (minutes: number) => `GET /api/zones/${G1.id}/quote?durationMinutes=${minutes}`

function quote(durationMinutes: number, amount: number): Quote {
  return {
    zoneId: G1.id,
    durationMinutes,
    amount,
    currency: 'RSD',
    startAt: '2026-11-24T19:30:00Z',
    endAt: new Date(Date.parse('2026-11-24T19:30:00Z') + durationMinutes * 60_000).toISOString(),
  }
}

function order(amount: number): Order {
  return {
    id: 'o1',
    type: 'INITIAL',
    status: 'PENDING_PAYMENT',
    zoneId: G1.id,
    zoneName: G1.name,
    vehicleId: car.id,
    plateNumber: car.plateNumber,
    durationMinutes: 60,
    amount,
    currency: 'RSD',
    expiresAt: '2026-11-24T19:45:00Z',
    sessionId: null,
    globalTransactionId: null,
    createdAt: '2026-11-24T19:30:00Z',
  }
}

const ok = (status: number, body?: unknown): RouteReply => () => jsonResponse(status, body)

function routes(extra: Record<string, RouteReply | RouteReply[]> = {}) {
  return mockRoutes({
    'POST /api/zones': ok(200, [Z1, G1]),
    'GET /api/vehicles': ok(200, [van, car]),
    [quoteUrl(60)]: ok(200, quote(60, 100)),
    ...extra,
  })
}

async function openPage() {
  renderApp(`/park/${G1.id}`)
  await screen.findByText('100,00 RSD')
}

async function continueToSummary() {
  await userEvent.setup().click(screen.getByRole('button', { name: 'Nastavi' }))
  await screen.findByRole('heading', { name: 'Potvrda narudžbine' })
}

describe('NewParkingPage', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
    vi.mocked(redirectTo).mockClear()
  })

  it('shows the chosen zone', async () => {
    routes()

    await openPage()

    expect(screen.getByRole('heading', { name: 'Novo parkiranje' })).toBeInTheDocument()
    expect(screen.getByText('Garaža Spens (G1), Sutjeska 2, Novi Sad')).toBeInTheDocument()
  })

  it('shows quote for selection', async () => {
    routes()

    await openPage()

    expect(screen.getByLabelText('Trajanje')).toHaveValue('60')
    expect(screen.getByText('100,00 RSD')).toBeInTheDocument()
    expect(screen.getByText('24.11.2026. 21:30')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Nastavi' })).toBeEnabled()
  })

  it('offers the zone durations and the driver vehicles', async () => {
    routes()

    await openPage()

    const durations = within(screen.getByLabelText('Trajanje')).getAllByRole('option')
    expect(durations).toHaveLength(24)
    expect(durations[0]).toHaveTextContent('1 h')
    expect(within(screen.getByLabelText('Vozilo')).getAllByRole('option').map((o) => o.textContent))
      .toEqual(['BG456CD', 'NS123AB (Porodični auto)'])
  })

  it('asks for a new quote when the duration changes', async () => {
    const fetchMock = routes({ [quoteUrl(120)]: ok(200, quote(120, 200)) })
    await openPage()

    await userEvent.setup().selectOptions(screen.getByLabelText('Trajanje'), '120')

    expect(await screen.findByText('200,00 RSD')).toBeInTheDocument()
    expect(screen.getByText('24.11.2026. 22:30')).toBeInTheDocument()
    expect(requestsTo(fetchMock, quoteUrl(120))).toHaveLength(1)
  })

  it('explains a zone rule and disables Nastavi', async () => {
    routes({ [quoteUrl(60)]: () => problem(422, { code: 'FREE_PERIOD', detail: 'Parking is free now' }) })
    renderApp(`/park/${G1.id}`)

    expect(await screen.findByText('Parkiranje je u ovom terminu besplatno, plaćanje nije potrebno.'))
      .toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Nastavi' })).toBeDisabled()
  })

  it('summary shows frozen order amount', async () => {
    const fetchMock = routes({ 'POST /api/parking-orders': ok(201, order(120)) })
    await openPage()
    await userEvent.setup().selectOptions(screen.getByLabelText('Vozilo'), car.id)

    await continueToSummary()

    expect(requestsTo(fetchMock, 'POST /api/parking-orders')[0].body)
      .toEqual({ zoneId: G1.id, vehicleId: car.id, durationMinutes: 60 })
    const summary = within(screen.getByRole('region', { name: 'Potvrda narudžbine' }))
    expect(summary.getByText('Garaža Spens')).toBeInTheDocument()
    expect(summary.getByText('NS123AB')).toBeInTheDocument()
    expect(summary.getByText('1 h')).toBeInTheDocument()
    expect(summary.getByText('120,00 RSD')).toBeInTheDocument()
    expect(summary.getByText('24.11.2026. 20:45')).toBeInTheDocument()
    expect(summary.getByText('Cena je ažurirana')).toBeInTheDocument()
  })

  it('says nothing about the price when it did not change', async () => {
    routes({ 'POST /api/parking-orders': ok(201, order(100)) })
    await openPage()

    await continueToSummary()

    expect(screen.queryByText('Cena je ažurirana')).not.toBeInTheDocument()
  })

  it('explains that the vehicle is already parked', async () => {
    routes({ 'POST /api/parking-orders': () => problem(409, { detail: 'Vehicle has an active session' }) })
    await openPage()

    await userEvent.setup().click(screen.getByRole('button', { name: 'Nastavi' }))

    expect(await screen.findByText('Ovo vozilo već ima aktivnu parking sesiju.')).toBeInTheDocument()
  })

  it('pay redirects to checkoutUrl once', async () => {
    const fetchMock = routes({
      'POST /api/parking-orders': ok(201, order(100)),
      'POST /api/parking-orders/o1/payment': ok(200, { paymentId: 'p-1', checkoutUrl: 'https://psp.test/checkout/p-1' }),
    })
    await openPage()
    await continueToSummary()

    await userEvent.setup().dblClick(screen.getByRole('button', { name: 'Plati' }))

    await waitFor(() => expect(redirectTo).toHaveBeenCalledWith('https://psp.test/checkout/p-1'))
    expect(redirectTo).toHaveBeenCalledOnce()
    expect(requestsTo(fetchMock, 'POST /api/parking-orders/o1/payment')).toHaveLength(1)
    expect(screen.getByRole('button', { name: 'Plati' })).toBeDisabled()
  })

  it('psp unavailable keeps user on summary', async () => {
    routes({
      'POST /api/parking-orders': ok(201, order(100)),
      'POST /api/parking-orders/o1/payment': () => problem(503, { detail: 'PSP unavailable' }),
    })
    await openPage()
    await continueToSummary()

    await userEvent.setup().click(screen.getByRole('button', { name: 'Plati' }))

    expect(await screen.findByText('Servis za plaćanje trenutno nije dostupan, pokušajte ponovo.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Plati' })).toBeEnabled()
    expect(redirectTo).not.toHaveBeenCalled()
  })

  it('goes back to the choice when the order can no longer be paid', async () => {
    routes({
      'POST /api/parking-orders': ok(201, order(100)),
      'POST /api/parking-orders/o1/payment': () => problem(409, { detail: 'Order expired' }),
    })
    await openPage()
    await continueToSummary()

    await userEvent.setup().click(screen.getByRole('button', { name: 'Plati' }))

    expect(await screen.findByText('Narudžbina je istekla ili je već obrađena. Napravite novu.')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Potvrda narudžbine' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Nastavi' })).toBeInTheDocument()
  })

  it('no vehicles links to vehicles page', async () => {
    routes({ 'GET /api/vehicles': ok(200, []) })
    renderApp(`/park/${G1.id}`)

    expect(await screen.findByRole('link', { name: 'Dodajte vozilo' })).toHaveAttribute('href', '/vehicles')
    expect(screen.queryByRole('button', { name: 'Nastavi' })).not.toBeInTheDocument()
  })

  it('says when the zone does not exist or is not active', async () => {
    routes({ 'POST /api/zones': ok(200, [Z1]) })
    renderApp(`/park/${G1.id}`)

    expect(await screen.findByText('Zona nije pronađena ili trenutno nije aktivna.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Nazad na zone' })).toHaveAttribute('href', '/zones')
  })
})
