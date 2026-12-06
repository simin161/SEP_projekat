/** Same rule as parking-service (VehicleRequest), checked after normalizing. */
const PLATE_PATTERN = /^[A-ZČĆŽŠĐ0-9]{2,12}$/

export const PLATE_RULE_MESSAGE = 'Registarska oznaka mora imati od 2 do 12 slova ili cifara.'

/** Uppercase, without spaces, dots and dashes — as the server stores it. */
export function normalizePlate(plate: string): string {
  return plate.toUpperCase().replace(/[\s.-]/g, '')
}

export function isValidPlate(normalizedPlate: string): boolean {
  return PLATE_PATTERN.test(normalizedPlate)
}
