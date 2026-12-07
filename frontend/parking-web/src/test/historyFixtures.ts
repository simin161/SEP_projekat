import type { Page } from '../api/page'
import type { Order } from '../parking/types'
import type { PaymentLine, Session } from '../sessions/types'
import { G1 } from './zoneFixtures'

export function session(overrides: Partial<Session> = {}): Session {
  return {
    id: 's1',
    zoneId: G1.id,
    zoneName: G1.name,
    plateNumber: 'NS123AB',
    startAt: '2026-11-24T18:30:00Z',
    endAt: '2026-11-24T19:30:00Z',
    displayStatus: 'ACTIVE',
    remainingSeconds: 1200,
    extensionsCount: 0,
    payments: [],
    ...overrides,
  }
}

export function paymentLine(overrides: Partial<PaymentLine> = {}): PaymentLine {
  return {
    orderId: 'o1',
    type: 'INITIAL',
    amount: 100,
    currency: 'RSD',
    globalTransactionId: 'GTX-1',
    status: 'COMPLETED',
    paidAt: '2026-11-24T18:30:00Z',
    ...overrides,
  }
}

export function order(overrides: Partial<Order> = {}): Order {
  return {
    id: 'o1',
    type: 'INITIAL',
    status: 'COMPLETED',
    zoneId: G1.id,
    zoneName: G1.name,
    vehicleId: 'v1',
    plateNumber: 'NS123AB',
    durationMinutes: 60,
    amount: 100,
    currency: 'RSD',
    expiresAt: '2026-11-24T18:45:00Z',
    sessionId: 's1',
    globalTransactionId: 'GTX-1',
    createdAt: '2026-11-24T18:30:00Z',
    ...overrides,
  }
}

/** One page of a list, as the server sends it. */
export function page<T>(content: T[], number = 0, totalPages = 1): Page<T> {
  return { content, page: { size: 20, number, totalElements: content.length, totalPages } }
}
