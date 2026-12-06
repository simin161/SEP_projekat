import { describe, expect, it } from 'vitest'
import { A1, G1, Z1 } from '../test/zoneFixtures'
import { formatExtension, formatFreeHours, formatTariff, formatTariffHours } from './formatZone'
import type { Tariff, ZoneRule } from './types'

const NBSP = ' '

function tariff(billingFrom: string, billingTo: string): Tariff {
  return { billingFrom, billingTo, pricePerHour: 1 }
}

describe('formatTariffHours', () => {
  it('shows the interval', () => {
    expect(formatTariffHours(tariff('07:00', '21:00'))).toBe('07:00–21:00')
  })

  it('whole day billing', () => {
    expect(formatTariffHours(tariff('00:00', '00:00'))).toBe('ceo dan')
  })

  it('takes the first five characters of a time with seconds', () => {
    expect(formatTariffHours(tariff('22:00:00', '07:00:00'))).toBe('22:00–07:00')
  })
})

describe('formatTariff', () => {
  it('shows hours and price per hour', () => {
    expect(formatTariff(G1.tariffs[1], 'RSD')).toBe(`22:00–07:00: 40,00${NBSP}RSD/h`)
  })

  it('shows a whole-day tariff', () => {
    expect(formatTariff(A1.tariffs[0], 'EUR')).toBe(`ceo dan: 2,50${NBSP}€/h`)
  })
})

describe('formatFreeHours', () => {
  it('finds the free period across midnight', () => {
    expect(formatFreeHours(Z1.tariffs)).toEqual(['21:00–07:00'])
  })

  it('is empty when tariffs cover the whole day', () => {
    expect(formatFreeHours(G1.tariffs)).toEqual([])
    expect(formatFreeHours(A1.tariffs)).toEqual([])
  })

  it('finds several free periods', () => {
    expect(formatFreeHours([tariff('07:00', '12:00'), tariff('14:00', '20:00')]))
      .toEqual(['12:00–14:00', '20:00–07:00'])
  })

  it('is the whole day without tariffs', () => {
    expect(formatFreeHours([])).toEqual(['ceo dan'])
  })
})

describe('formatExtension', () => {
  const rule = (extensionsAllowed: boolean, maxExtensionCount: number | null, maxMinutesPerExtension: number) =>
    ({ ...Z1.rule, extensionsAllowed, maxExtensionCount, maxMinutesPerExtension }) as ZoneRule

  it('not allowed', () => {
    expect(formatExtension(rule(false, 0, 0))).toBe('nije dozvoljeno')
  })

  it('limited number of extensions', () => {
    expect(formatExtension(rule(true, 1, 60))).toBe('do 60 min, najviše 1 put')
    expect(formatExtension(rule(true, 3, 30))).toBe('do 30 min, najviše 3 puta')
  })

  it('extension text', () => {
    expect(formatExtension(rule(true, null, 120))).toBe('do 120 min, bez ograničenja broja')
  })
})
