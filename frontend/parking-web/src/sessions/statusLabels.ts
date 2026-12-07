import type { OrderStatus } from '../parking/types'
import type { SessionStatus } from './types'

export const ORDER_STATUS_LABELS: Record<OrderStatus, string> = {
  PENDING_PAYMENT: 'Čeka plaćanje',
  PAID: 'Plaćeno, aktivira se',
  COMPLETED: 'Plaćeno',
  FAILED: 'Neuspešno',
  EXPIRED: 'Isteklo',
  REFUND_REQUIRED: 'Čeka povraćaj',
  REFUNDED: 'Vraćeno',
}

export const SESSION_STATUS_LABELS: Record<SessionStatus, string> = {
  ACTIVE: 'Aktivna',
  EXPIRED_PENDING_EXTENSION: 'Čeka produženje',
  EXPIRED: 'Završena',
}
