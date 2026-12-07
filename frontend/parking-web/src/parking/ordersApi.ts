import { apiFetch } from '../api/http'
import type { Page } from '../api/page'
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

  /** The driver's order paid with this PSP payment; 404 until the PSP's payment id is saved. */
  getByPayment(paymentId: string): Promise<Order> {
    return apiFetch(`/api/parking-orders/by-payment/${encodeURIComponent(paymentId)}`)
  },

  /** All the driver's orders, unpaid and expired ones too, newest first. */
  list(page: number): Promise<Page<Order>> {
    return apiFetch(`/api/parking-orders?page=${page}`)
  },
}
