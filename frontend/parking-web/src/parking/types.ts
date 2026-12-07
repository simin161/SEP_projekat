export type OrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'COMPLETED'
  | 'FAILED'
  | 'EXPIRED'
  | 'REFUND_REQUIRED'
  | 'REFUNDED'

export type OrderType = 'INITIAL' | 'EXTENSION'

/** Price offer for a zone and duration; not binding, the order freezes the real amount. */
export interface Quote {
  zoneId: string
  durationMinutes: number
  amount: number
  currency: string
  startAt: string
  endAt: string
}

export interface Order {
  id: string
  type: OrderType
  status: OrderStatus
  zoneId: string
  zoneName: string
  vehicleId: string
  plateNumber: string
  durationMinutes: number
  /** Frozen at creation; this is what the PSP charges. */
  amount: number
  currency: string
  /** Pay before this time. */
  expiresAt: string
  /** null until the payment is confirmed and the session activated. */
  sessionId: string | null
  /** The bank's transaction id; null until the payment succeeds. */
  globalTransactionId: string | null
  createdAt: string
}

export interface PaymentStart {
  paymentId: string
  checkoutUrl: string
}
