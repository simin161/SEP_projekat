import { useEffect, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { ordersApi } from '../parking/ordersApi'
import type { Order, OrderStatus } from '../parking/types'

/** Statuses the order never leaves. */
const FINAL_STATUSES: ReadonlySet<OrderStatus> = new Set(['COMPLETED', 'EXPIRED', 'FAILED', 'REFUND_REQUIRED', 'REFUNDED'])

export interface PollState {
  order?: Order
  /** The time limit passed before the order reached a final status. */
  timedOut: boolean
  /** The last request failed (other than 404); cleared by the next answer. */
  error?: unknown
}

export interface PollOptions {
  intervalMs?: number
  timeoutMs?: number
}

/**
 * Asks the server for the order of a payment every 2 s until its status is final or 60 s pass.
 * A 404 does not stop it: the driver may come back before the PSP's payment id is saved.
 */
export function usePollOrder(
  paymentId: string | null,
  { intervalMs = 2000, timeoutMs = 60_000 }: PollOptions = {},
): PollState {
  const [state, setState] = useState<PollState>({ timedOut: false })

  useEffect(() => {
    if (paymentId === null) {
      return
    }
    const id = paymentId
    let active = true
    let timer: ReturnType<typeof setTimeout> | undefined
    const deadline = Date.now() + timeoutMs

    async function poll() {
      try {
        const order = await ordersApi.getByPayment(id)
        if (!active) {
          return
        }
        setState((current) => ({ ...current, order, error: undefined }))
        if (FINAL_STATUSES.has(order.status)) {
          return
        }
      } catch (e) {
        if (!active) {
          return
        }
        if (!(e instanceof ApiError && e.status === 404)) {
          setState((current) => ({ ...current, error: e }))
        }
      }
      if (Date.now() >= deadline) {
        setState((current) => ({ ...current, timedOut: true }))
        return
      }
      // The next request starts only after this one is answered, so they never overlap.
      timer = setTimeout(() => void poll(), intervalMs)
    }

    void poll()
    return () => {
      active = false
      clearTimeout(timer)
    }
  }, [paymentId, intervalMs, timeoutMs])

  return state
}
