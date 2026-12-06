import { formatMoney } from '../common/formatMoney'
import type { Tariff, ZoneRule } from './types'

const WHOLE_DAY = 'ceo dan'
const MINUTES_PER_DAY = 24 * 60

/** The server sends "07:00"; "07:00:00" is accepted too. */
function hhmm(time: string): string {
  return time.slice(0, 5)
}

function toMinutes(time: string): number {
  const [hours, minutes] = hhmm(time).split(':').map(Number)
  return hours * 60 + minutes
}

function toTime(minutes: number): string {
  const hours = Math.floor(minutes / 60) % 24
  return `${String(hours).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`
}

export function formatTariffHours(tariff: Tariff): string {
  const from = hhmm(tariff.billingFrom)
  const to = hhmm(tariff.billingTo)
  return from === to ? WHOLE_DAY : `${from}–${to}`
}

export function formatTariff(tariff: Tariff, currency: string): string {
  return `${formatTariffHours(tariff)}: ${formatMoney(tariff.pricePerHour, currency)}/h`
}

/** Periods of the day not covered by any tariff (parking is free then), e.g. ["21:00–07:00"]. */
export function formatFreeHours(tariffs: Tariff[]): string[] {
  const billed = billedMinutes(tariffs)
  const firstBilled = billed.indexOf(true)
  if (firstBilled === -1) {
    return [WHOLE_DAY]
  }

  // Scan one full day starting at a billed minute, so a free period across midnight stays in one piece.
  const periods: string[] = []
  let freeStart: number | null = null
  for (let offset = 1; offset <= MINUTES_PER_DAY; offset++) {
    const minute = (firstBilled + offset) % MINUTES_PER_DAY
    if (!billed[minute] && freeStart === null) {
      freeStart = minute
    } else if (billed[minute] && freeStart !== null) {
      periods.push(`${toTime(freeStart)}–${toTime(minute)}`)
      freeStart = null
    }
  }
  return periods
}

function billedMinutes(tariffs: Tariff[]): boolean[] {
  const billed = new Array<boolean>(MINUTES_PER_DAY).fill(false)
  for (const tariff of tariffs) {
    const from = toMinutes(tariff.billingFrom)
    const length = (toMinutes(tariff.billingTo) - from + MINUTES_PER_DAY) % MINUTES_PER_DAY || MINUTES_PER_DAY
    for (let i = 0; i < length; i++) {
      billed[(from + i) % MINUTES_PER_DAY] = true
    }
  }
  return billed
}

export function formatDurationRange(rule: ZoneRule): string {
  return `od ${rule.minParkingMinutes} do ${rule.maxParkingMinutes} min, korak ${rule.parkingStepMinutes} min`
}

export function formatExtension(rule: ZoneRule): string {
  if (!rule.extensionsAllowed) {
    return 'nije dozvoljeno'
  }
  const count = rule.maxExtensionCount === null
    ? 'bez ograničenja broja'
    : `najviše ${rule.maxExtensionCount} ${timesWord(rule.maxExtensionCount)}`
  return `do ${rule.maxMinutesPerExtension} min, ${count}`
}

/** "1 put", "21 put", but "2 puta", "11 puta". */
function timesWord(count: number): string {
  return count % 10 === 1 && count % 100 !== 11 ? 'put' : 'puta'
}
