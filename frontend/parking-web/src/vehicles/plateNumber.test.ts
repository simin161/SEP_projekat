import { describe, expect, it } from 'vitest'
import { isValidPlate, normalizePlate } from './plateNumber'

describe('plateNumber', () => {
  it('normalizes like the server: uppercase, no spaces, dots or dashes', () => {
    expect(normalizePlate(' ns 123-ab ')).toBe('NS123AB')
    expect(normalizePlate('bg.456.čš')).toBe('BG456ČŠ')
  })

  it.each(['NS123AB', 'BG456ČŠ', 'AB', 'ABCDEF123456'])('accepts %s', (plate) => {
    expect(isValidPlate(plate)).toBe(true)
  })

  it.each(['', 'A', 'ABCDEF1234567', 'NS_123', 'NS123Ä'])('rejects %s', (plate) => {
    expect(isValidPlate(plate)).toBe(false)
  })
})
