export interface ZoneRule {
  minParkingMinutes: number
  maxParkingMinutes: number
  parkingStepMinutes: number
  extensionsAllowed: boolean
  /** null = unlimited. */
  maxExtensionCount: number | null
  maxMinutesPerExtension: number
}

/** billingFrom == billingTo covers the whole day; a tariff may cross midnight (22:00–07:00). */
export interface Tariff {
  billingFrom: string
  billingTo: string
  pricePerHour: number
}

export interface Zone {
  id: string
  code: string
  name: string
  location: string
  currency: string
  rule: ZoneRule
  tariffs: Tariff[]
}
