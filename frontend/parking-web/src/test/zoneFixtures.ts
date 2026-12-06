import type { Zone } from '../zones/types'

/** Same values as the demo zones in V2__seed_demo_zones.sql. */
export const Z1: Zone = {
  id: 'a0000000-0000-0000-0000-000000000001',
  code: 'Z1',
  name: 'Ekstra zona – Centar',
  location: 'Centar, Novi Sad',
  currency: 'RSD',
  rule: {
    minParkingMinutes: 15,
    maxParkingMinutes: 60,
    parkingStepMinutes: 15,
    extensionsAllowed: false,
    maxExtensionCount: 0,
    maxMinutesPerExtension: 0,
  },
  tariffs: [{ billingFrom: '07:00', billingTo: '21:00', pricePerHour: 120 }],
}

export const G1: Zone = {
  id: 'a0000000-0000-0000-0000-000000000004',
  code: 'G1',
  name: 'Garaža Spens',
  location: 'Sutjeska 2, Novi Sad',
  currency: 'RSD',
  rule: {
    minParkingMinutes: 60,
    maxParkingMinutes: 1440,
    parkingStepMinutes: 60,
    extensionsAllowed: true,
    maxExtensionCount: null,
    maxMinutesPerExtension: 1440,
  },
  tariffs: [
    { billingFrom: '07:00', billingTo: '22:00', pricePerHour: 100 },
    { billingFrom: '22:00', billingTo: '07:00', pricePerHour: 40 },
  ],
}

export const A1: Zone = {
  id: 'a0000000-0000-0000-0000-000000000005',
  code: 'A1',
  name: 'Aerodrom – dugo parkiranje',
  location: 'Aerodrom Nikola Tesla',
  currency: 'EUR',
  rule: {
    minParkingMinutes: 60,
    maxParkingMinutes: 1440,
    parkingStepMinutes: 60,
    extensionsAllowed: false,
    maxExtensionCount: 0,
    maxMinutesPerExtension: 0,
  },
  tariffs: [{ billingFrom: '00:00', billingTo: '00:00', pricePerHour: 2.5 }],
}
