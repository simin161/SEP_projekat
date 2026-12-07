import { describe, expect, it } from 'vitest'
import type { Order, OrderStatus } from '../parking/types'
import { resultMessage } from './resultMessage'

function order(status: OrderStatus): Order {
  return {
    id: 'o1',
    type: 'INITIAL',
    status,
    zoneId: 'z1',
    zoneName: 'Garaža Spens',
    vehicleId: 'v1',
    plateNumber: 'NS123AB',
    durationMinutes: 60,
    amount: 100,
    currency: 'RSD',
    expiresAt: '2026-11-24T19:45:00Z',
    sessionId: null,
    globalTransactionId: null,
    createdAt: '2026-11-24T19:30:00Z',
  }
}

describe('resultMessage', () => {
  it.each<[OrderStatus, string]>([
    ['COMPLETED', 'success'],
    ['PENDING_PAYMENT', 'pending'],
    ['PAID', 'pending'],
    ['EXPIRED', 'failure'],
    ['FAILED', 'failure'],
    ['REFUND_REQUIRED', 'failure'],
    ['REFUNDED', 'failure'],
  ])('%s → %s', (status, tone) => {
    expect(resultMessage(order(status), false).tone).toBe(tone)
  })

  it('says the parking is active when the order is completed', () => {
    expect(resultMessage(order('COMPLETED'), false).title).toBe('Parking je aktiviran')
  })

  it.each<OrderStatus>(['EXPIRED', 'FAILED'])('says the payment failed when the order is %s', (status) => {
    const message = resultMessage(order(status), false)

    expect(message.title).toBe('Plaćanje nije uspelo')
    expect(message.text).toBe('Parking nije aktiviran.')
  })

  it.each<OrderStatus>(['REFUND_REQUIRED', 'REFUNDED'])('promises a refund when the order is %s', (status) => {
    expect(resultMessage(order(status), false).text)
      .toBe('Plaćanje je primljeno, ali parking nije aktiviran. Iznos će biti vraćen.')
  })

  it('says the payment is being processed while the order waits for payment', () => {
    expect(resultMessage(order('PENDING_PAYMENT'), false).title).toBe('Plaćanje se obrađuje…')
  })

  it('says the payment is being processed while the order is not known yet', () => {
    expect(resultMessage(undefined, false)).toMatchObject({ tone: 'pending', title: 'Plaćanje se obrađuje…' })
  })

  it('explains the delay when the order still waits after the time limit', () => {
    const message = resultMessage(order('PENDING_PAYMENT'), true)

    expect(message.tone).toBe('pending')
    expect(message.title).toBe('Potvrda plaćanja kasni')
    expect(message.text).toBe('Proverite aktivne sesije za nekoliko minuta.')
  })

  it('says the payment was not found when no order came before the time limit', () => {
    expect(resultMessage(undefined, true)).toMatchObject({ tone: 'failure', title: 'Plaćanje nije pronađeno' })
  })

  it('ignores the time limit once the order has a final status', () => {
    expect(resultMessage(order('COMPLETED'), true).tone).toBe('success')
  })
})
