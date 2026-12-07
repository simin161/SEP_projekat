import { describe, expect, it } from 'vitest'
import { formatRemaining } from './formatRemaining'

describe('formatRemaining', () => {
  it.each([
    [3900, '1 h 05 min'],
    [3600, '1 h 00 min'],
    [86_400, '24 h 00 min'],
    [1200, '20 min 00 s'],
    [249, '4 min 09 s'],
    [60, '1 min 00 s'],
    [59, '59 s'],
    [1, '1 s'],
    [0, 'isteklo'],
    [-5, 'isteklo'],
  ])('%i → %s', (seconds, text) => {
    expect(formatRemaining(seconds)).toBe(text)
  })
})
