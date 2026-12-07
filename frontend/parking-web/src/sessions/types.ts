import type { OrderStatus, OrderType } from '../parking/types'

export type SessionStatus = 'ACTIVE' | 'EXPIRED_PENDING_EXTENSION' | 'EXPIRED'

/** One payment of a session (the first one, then each extension). */
export interface PaymentLine {
  orderId: string
  type: OrderType
  amount: number
  currency: string
  globalTransactionId: string | null
  status: OrderStatus
  /** null unless the payment succeeded. */
  paidAt: string | null
}

export interface Session {
  id: string
  zoneId: string
  zoneName: string
  plateNumber: string
  startAt: string
  endAt: string
  /** Computed by the server: an active session past its end is already EXPIRED here. */
  displayStatus: SessionStatus
  /** Seconds left when the server answered; 0 once the session ended. */
  remainingSeconds: number
  extensionsCount: number
  payments: PaymentLine[]
}
