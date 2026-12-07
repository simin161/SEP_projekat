import { screen, within } from '@testing-library/react'
import { beforeEach, describe, expect, it } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import type { Order, OrderStatus } from '../parking/types'
import { jsonResponse, mockRoutes } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'
import { G1 } from '../test/zoneFixtures'

const URL_P1 = 'GET /api/parking-orders/by-payment/p-1'

function order(status: OrderStatus): Order {
  return {
    id: 'o1',
    type: 'INITIAL',
    status,
    zoneId: G1.id,
    zoneName: G1.name,
    vehicleId: 'v1',
    plateNumber: 'NS123AB',
    durationMinutes: 60,
    amount: 100,
    currency: 'RSD',
    expiresAt: '2026-11-24T19:45:00Z',
    sessionId: status === 'COMPLETED' ? 's1' : null,
    globalTransactionId: status === 'COMPLETED' ? 'GTX-1' : null,
    createdAt: '2026-11-24T19:30:00Z',
  }
}

function answer(status: OrderStatus) {
  return mockRoutes({ [URL_P1]: () => jsonResponse(200, order(status)) })
}

function main() {
  return within(screen.getByRole('main'))
}

describe('PaymentResultPage', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
  })

  it('shows failure on the success address when the server says the order expired', async () => {
    answer('EXPIRED')
    renderApp('/payment/success?paymentId=p-1')

    expect(await screen.findByRole('heading', { name: 'Plaćanje nije uspelo' })).toBeInTheDocument()
    expect(main().getByText('Parking nije aktiviran.')).toBeInTheDocument()
    expect(main().getByRole('link', { name: 'Pokušaj ponovo' })).toHaveAttribute('href', `/park/${G1.id}`)
  })

  it('shows success on the failed address when the server says the order is completed', async () => {
    answer('COMPLETED')
    renderApp('/payment/failed?paymentId=p-1')

    expect(await screen.findByRole('heading', { name: 'Parking je aktiviran' })).toBeInTheDocument()
    expect(main().getByText(G1.name)).toBeInTheDocument()
    expect(main().getByText('NS123AB')).toBeInTheDocument()
    expect(main().getByText('100,00 RSD')).toBeInTheDocument()
    expect(main().getByRole('link', { name: 'Aktivne sesije' })).toHaveAttribute('href', '/sessions')
    expect(main().queryByRole('link', { name: 'Pokušaj ponovo' })).not.toBeInTheDocument()
  })

  it('promises a refund when the payment came but the parking was not activated', async () => {
    answer('REFUND_REQUIRED')
    renderApp('/payment/error?paymentId=p-1')

    expect(await main().findByText('Plaćanje je primljeno, ali parking nije aktiviran. Iznos će biti vraćen.'))
      .toBeInTheDocument()
    expect(main().queryByRole('link', { name: 'Pokušaj ponovo' })).not.toBeInTheDocument()
  })

  it('says the payment is being processed while the order waits for payment', async () => {
    answer('PENDING_PAYMENT')
    renderApp('/payment/success?paymentId=p-1')

    expect(await screen.findByRole('heading', { name: 'Plaćanje se obrađuje…' })).toBeInTheDocument()
    expect(main().getByText(G1.name)).toBeInTheDocument()
  })

  it('says the payment was not found without a payment id, and asks nothing', () => {
    const fetchMock = mockRoutes({})
    renderApp('/payment/success')

    expect(screen.getByRole('heading', { name: 'Plaćanje nije pronađeno' })).toBeInTheDocument()
    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('sends a logged-out driver to login and back to the same result', () => {
    tokenStore.clear()
    mockRoutes({})
    renderApp('/payment/success?paymentId=p-1')

    expect(currentLocation())
      .toBe(`/login?next=${encodeURIComponent('/payment/success?paymentId=p-1')}`)
  })
})
