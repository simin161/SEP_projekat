import { describe, expect, it, vi } from 'vitest'
import { formatMoney } from './formatMoney'

const NBSP = ' '

describe('formatMoney', () => {
  it('formats dinars with two decimals', () => {
    expect(formatMoney(40, 'RSD')).toBe(`40,00${NBSP}RSD`)
  })

  it('formats euros', () => {
    expect(formatMoney(2.5, 'EUR')).toBe(`2,50${NBSP}€`)
  })

  it('groups thousands', () => {
    expect(formatMoney(1234.5, 'RSD')).toBe(`1.234,50${NBSP}RSD`)
  })

  it('always asks for exactly two decimals', () => {
    // Browser locale data gives RSD 0 decimals (Chromium shows 1234.5 as "1.235 RSD"), Node's gives 2,
    // so the expected outputs above cannot catch it here.
    const numberFormat = vi.spyOn(Intl, 'NumberFormat')

    formatMoney(1234.5, 'RSD')

    expect(numberFormat).toHaveBeenCalledWith('sr-Latn-RS', expect.objectContaining({
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    }))
  })
})
