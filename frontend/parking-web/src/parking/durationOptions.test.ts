import { describe, expect, it } from 'vitest'
import { G1, Z1 } from '../test/zoneFixtures'
import { durationOptions } from './durationOptions'

describe('durationOptions', () => {
  it('Z1: 15..60 step 15', () => {
    expect(durationOptions(Z1.rule)).toEqual([15, 30, 45, 60])
  })

  it('G1: 60..1440 step 60 has 24 options', () => {
    const options = durationOptions(G1.rule)

    expect(options).toHaveLength(24)
    expect(options[0]).toBe(60)
    expect(options[23]).toBe(1440)
  })
})
