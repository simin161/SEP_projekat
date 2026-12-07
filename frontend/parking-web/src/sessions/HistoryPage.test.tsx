import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockRoutes, requestsTo, type RouteReply } from '../test/fetchMock'
import { order, page, paymentLine, session } from '../test/historyFixtures'
import { renderApp } from '../test/renderApp'
import { G1 } from '../test/zoneFixtures'

const SESSIONS = (n: number) => `GET /api/sessions?page=${n}`
const ORDERS = (n: number) => `GET /api/parking-orders?page=${n}`

const ok = (body: unknown): RouteReply => () => jsonResponse(200, body)

function main() {
  return within(screen.getByRole('main'))
}

async function openPaymentsTab() {
  await userEvent.setup().click(screen.getByRole('tab', { name: 'Plaćanja' }))
}

describe('HistoryPage', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
  })

  it('opens on parkings, each with its payments', async () => {
    mockRoutes({
      [SESSIONS(0)]: ok(page([
        session({
          displayStatus: 'EXPIRED',
          remainingSeconds: 0,
          startAt: '2026-11-24T18:30:00Z',
          endAt: '2026-11-24T19:30:00Z',
          payments: [paymentLine({
            amount: 100,
            globalTransactionId: 'GTX-1',
            status: 'COMPLETED',
            paidAt: '2026-11-24T18:31:00Z',
          })],
        }),
      ])),
    })
    renderApp('/history')

    expect(await main().findByText(G1.name)).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Parkiranja' })).toHaveAttribute('aria-selected', 'true')
    expect(main().getByText('NS123AB')).toBeInTheDocument()
    expect(main().getByText('24.11.2026. 19:30')).toBeInTheDocument()
    expect(main().getByText('24.11.2026. 20:30')).toBeInTheDocument()
    expect(main().getByText('Završena')).toBeInTheDocument()
    expect(main().getByText('24.11.2026. 19:31')).toBeInTheDocument()
    expect(main().getByText('100,00 RSD')).toBeInTheDocument()
    expect(main().getByText('Plaćeno')).toBeInTheDocument()
    expect(main().getByText('GTX-1')).toBeInTheDocument()
  })

  it('shows an active session as active', async () => {
    mockRoutes({ [SESSIONS(0)]: ok(page([session({ displayStatus: 'ACTIVE' })])) })
    renderApp('/history')

    expect(await main().findByText('Aktivna')).toBeInTheDocument()
  })

  it('payments tab shows transaction id and Serbian status', async () => {
    mockRoutes({
      [SESSIONS(0)]: ok(page([])),
      [ORDERS(0)]: ok(page([
        order({ id: 'o1', status: 'COMPLETED', globalTransactionId: 'GTX-1', amount: 100 }),
        order({ id: 'o2', status: 'PENDING_PAYMENT', globalTransactionId: null, amount: 2.5, currency: 'EUR', sessionId: null }),
      ])),
    })
    renderApp('/history')
    await openPaymentsTab()

    const rows = (await main().findAllByRole('row')).slice(1)
    expect(rows).toHaveLength(2)
    const paid = within(rows[0])
    expect(paid.getByText('24.11.2026. 19:30')).toBeInTheDocument()
    expect(paid.getByText(G1.name)).toBeInTheDocument()
    expect(paid.getByText('NS123AB')).toBeInTheDocument()
    expect(paid.getByText('100,00 RSD')).toBeInTheDocument()
    expect(paid.getByText('Plaćeno')).toBeInTheDocument()
    expect(paid.getByText('GTX-1')).toBeInTheDocument()
    const pending = within(rows[1])
    expect(pending.getByText('Čeka plaćanje')).toBeInTheDocument()
    expect(pending.getByText(/2,50\s€/)).toBeInTheDocument()
    expect(pending.getByText('—')).toBeInTheDocument()
  })

  it.each([
    ['EXPIRED', 'Isteklo'],
    ['FAILED', 'Neuspešno'],
    ['REFUND_REQUIRED', 'Čeka povraćaj'],
    ['REFUNDED', 'Vraćeno'],
  ] as const)('names status %s in Serbian', async (status, label) => {
    mockRoutes({
      [SESSIONS(0)]: ok(page([])),
      [ORDERS(0)]: ok(page([order({ status })])),
    })
    renderApp('/history')
    await openPaymentsTab()

    expect(await main().findByText(label)).toBeInTheDocument()
  })

  it('pages through parkings', async () => {
    const fetchMock = mockRoutes({
      [SESSIONS(0)]: ok(page([session({ id: 's1', plateNumber: 'NS123AB' })], 0, 2)),
      [SESSIONS(1)]: ok(page([session({ id: 's2', plateNumber: 'BG456CD' })], 1, 2)),
    })
    const user = userEvent.setup()
    renderApp('/history')

    expect(await main().findByText('Strana 1 od 2')).toBeInTheDocument()
    expect(main().getByRole('button', { name: 'Prethodna' })).toBeDisabled()

    await user.click(main().getByRole('button', { name: 'Sledeća' }))

    expect(await main().findByText('BG456CD')).toBeInTheDocument()
    expect(requestsTo(fetchMock, SESSIONS(1))).toHaveLength(1)
    expect(main().getByText('Strana 2 od 2')).toBeInTheDocument()
    expect(main().getByRole('button', { name: 'Sledeća' })).toBeDisabled()
  })

  it('pages through payments', async () => {
    const fetchMock = mockRoutes({
      [SESSIONS(0)]: ok(page([])),
      [ORDERS(0)]: ok(page([order({ id: 'o1', globalTransactionId: 'GTX-1' })], 0, 3)),
      [ORDERS(1)]: ok(page([order({ id: 'o2', globalTransactionId: 'GTX-2' })], 1, 3)),
    })
    renderApp('/history')
    await openPaymentsTab()
    await main().findByText('GTX-1')

    await userEvent.setup().click(main().getByRole('button', { name: 'Sledeća' }))

    expect(await main().findByText('GTX-2')).toBeInTheDocument()
    expect(requestsTo(fetchMock, ORDERS(1))).toHaveLength(1)
  })

  it('hides paging when everything fits on one page', async () => {
    mockRoutes({ [SESSIONS(0)]: ok(page([session()])) })
    renderApp('/history')

    await main().findByText('NS123AB')
    expect(main().queryByRole('button', { name: 'Sledeća' })).not.toBeInTheDocument()
  })

  it('says so when there is nothing yet', async () => {
    mockRoutes({ [SESSIONS(0)]: ok(page([])), [ORDERS(0)]: ok(page([])) })
    renderApp('/history')

    expect(await main().findByText('Još nemate parkiranja.')).toBeInTheDocument()

    await openPaymentsTab()
    expect(await main().findByText('Još nemate plaćanja.')).toBeInTheDocument()
  })

  it('shows an error when the server cannot be reached', async () => {
    mockRoutes({ [SESSIONS(0)]: () => new TypeError('Failed to fetch') })
    renderApp('/history')

    expect(await screen.findByRole('alert')).toHaveTextContent('Server nije dostupan, pokušajte ponovo.')
  })
})
