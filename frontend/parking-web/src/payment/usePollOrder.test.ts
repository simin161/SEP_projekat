import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import type { Order, OrderStatus } from '../parking/types'
import { jsonResponse, mockRoutes, problem, type RouteReply } from '../test/fetchMock'
import { usePollOrder } from './usePollOrder'

const URL_P1 = 'GET /api/parking-orders/by-payment/p-1'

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

const reply = (status: OrderStatus): RouteReply => () => jsonResponse(200, order(status))

/** Lets pending requests finish and the given time pass. */
async function wait(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms))
}

describe('usePollOrder', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('asks every 2 s and stops on a final status', async () => {
    const fetchMock = mockRoutes({ [URL_P1]: [reply('PENDING_PAYMENT'), reply('PENDING_PAYMENT'), reply('COMPLETED')] })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(0)
    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(result.current.order?.status).toBe('PENDING_PAYMENT')

    await wait(2000)
    expect(fetchMock).toHaveBeenCalledTimes(2)

    await wait(2000)
    expect(fetchMock).toHaveBeenCalledTimes(3)
    expect(result.current.order?.status).toBe('COMPLETED')

    await wait(20_000)
    expect(fetchMock).toHaveBeenCalledTimes(3)
    expect(result.current.timedOut).toBe(false)
  })

  it('asks only once when the first answer is final', async () => {
    const fetchMock = mockRoutes({ [URL_P1]: reply('EXPIRED') })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(10_000)

    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(result.current.order?.status).toBe('EXPIRED')
  })

  it('times out after 60 s and stops asking', async () => {
    const fetchMock = mockRoutes({ [URL_P1]: reply('PENDING_PAYMENT') })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(58_000)
    expect(result.current.timedOut).toBe(false)

    await wait(2000)
    expect(result.current.timedOut).toBe(true)
    expect(result.current.order?.status).toBe('PENDING_PAYMENT')
    const calls = fetchMock.mock.calls.length
    expect(calls).toBeGreaterThanOrEqual(30)
    expect(calls).toBeLessThanOrEqual(31)

    await wait(10_000)
    expect(fetchMock).toHaveBeenCalledTimes(calls)
  })

  it('keeps asking after an early 404, because the payment id may not be saved yet', async () => {
    mockRoutes({ [URL_P1]: [() => problem(404), reply('PENDING_PAYMENT'), reply('COMPLETED')] })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(0)
    expect(result.current.order).toBeUndefined()
    expect(result.current.error).toBeUndefined()

    await wait(4000)
    expect(result.current.order?.status).toBe('COMPLETED')
  })

  it('times out without an order when every answer is 404', async () => {
    mockRoutes({ [URL_P1]: () => problem(404) })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(60_000)

    expect(result.current.timedOut).toBe(true)
    expect(result.current.order).toBeUndefined()
    expect(result.current.error).toBeUndefined()
  })

  it('reports a failed request and keeps asking', async () => {
    mockRoutes({ [URL_P1]: [() => new TypeError('Failed to fetch'), reply('COMPLETED')] })
    const { result } = renderHook(() => usePollOrder('p-1'))

    await wait(0)
    expect(result.current.error).toBeDefined()

    await wait(2000)
    expect(result.current.order?.status).toBe('COMPLETED')
    expect(result.current.error).toBeUndefined()
  })

  it('stops asking when the page is left', async () => {
    const fetchMock = mockRoutes({ [URL_P1]: reply('PENDING_PAYMENT') })
    const { unmount } = renderHook(() => usePollOrder('p-1'))

    await wait(0)
    unmount()
    await wait(10_000)

    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('asks nothing without a payment id', async () => {
    const fetchMock = mockRoutes({})
    renderHook(() => usePollOrder(null))

    await wait(10_000)

    expect(fetchMock).not.toHaveBeenCalled()
  })

  it('encodes the payment id in the address', async () => {
    const fetchMock = mockRoutes({ 'GET /api/parking-orders/by-payment/a%2Fb': reply('COMPLETED') })
    const { result } = renderHook(() => usePollOrder('a/b'))

    await wait(0)

    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(result.current.order?.status).toBe('COMPLETED')
  })
})
