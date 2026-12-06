import { apiFetch } from '../api/http'
import type { Order, PaymentStart } from './types'

export interface CreateOrderRequest {
  zoneId: string
  vehicleId: string
  durationMinutes: number
}

export const ordersApi = {
  create(request: CreateOrderRequest): Promise<Order> {
    return apiFetch('/api/parking-orders', { method: 'POST', body: JSON.stringify(request) })
  },

  /** Safe to retry: the server reuses the same payment for the same order. */
  startPayment(orderId: string): Promise<PaymentStart> {
    return apiFetch(`/api/parking-orders/${encodeURIComponent(orderId)}/payment`, { method: 'POST' })
  },
}
