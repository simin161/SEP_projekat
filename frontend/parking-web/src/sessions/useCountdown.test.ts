import { act, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useCountdown } from './useCountdown'

async function wait(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms))
}

describe('useCountdown', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('starts from the server value', () => {
    const { result } = renderHook(() => useCountdown(1200))

    expect(result.current).toBe(1200)
  })

  it('counts down every second to zero and stops there', async () => {
    const { result } = renderHook(() => useCountdown(2))

    await wait(1000)
    expect(result.current).toBe(1)

    await wait(2000)
    expect(result.current).toBe(0)

    await wait(5000)
    expect(result.current).toBe(0)
  })

  it('starts again from a new server value', async () => {
    const { result, rerender } = renderHook(({ seconds }) => useCountdown(seconds), { initialProps: { seconds: 10 } })

    await wait(3000)
    expect(result.current).toBe(7)

    rerender({ seconds: 100 })
    expect(result.current).toBe(100)

    await wait(1000)
    expect(result.current).toBe(99)
  })

  it('stays at zero when it starts there', async () => {
    const { result } = renderHook(() => useCountdown(0))

    await wait(3000)

    expect(result.current).toBe(0)
  })
})
