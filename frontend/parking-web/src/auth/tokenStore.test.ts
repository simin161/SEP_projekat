import { afterEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from './tokenStore'

describe('tokenStore', () => {
  afterEach(() => {
    vi.useRealTimers()
  })

  it('returns the stored token', () => {
    tokenStore.set('abc', 1800)

    expect(tokenStore.get()).toBe('abc')
  })

  it('treats an expired token as missing', () => {
    vi.useFakeTimers()
    tokenStore.set('abc', 1800)

    vi.advanceTimersByTime(1800 * 1000)

    expect(tokenStore.get()).toBeNull()
  })

  it('clears the token', () => {
    tokenStore.set('abc', 1800)

    tokenStore.clear()

    expect(tokenStore.get()).toBeNull()
  })
})
