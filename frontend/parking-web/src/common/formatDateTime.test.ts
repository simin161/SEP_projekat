import { describe, expect, it } from 'vitest'
import { formatDateTime } from './formatDateTime'

describe('formatDateTime', () => {
  it('shows UTC time in Belgrade winter time', () => {
    expect(formatDateTime('2026-11-24T19:30:00Z')).toBe('24.11.2026. 20:30')
  })

  it('shows UTC time in Belgrade summer time', () => {
    expect(formatDateTime('2026-07-01T05:05:00Z')).toBe('01.07.2026. 07:05')
  })
})
