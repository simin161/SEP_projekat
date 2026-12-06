import type { ZoneRule } from '../zones/types'

/** Allowed parking durations in minutes: from the zone's minimum to its maximum, in its steps. */
export function durationOptions(rule: ZoneRule): number[] {
  const options: number[] = []
  for (let minutes = rule.minParkingMinutes; minutes <= rule.maxParkingMinutes; minutes += rule.parkingStepMinutes) {
    options.push(minutes)
  }
  return options
}
