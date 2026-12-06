import { apiFetch } from '../api/http'
import type { Vehicle } from './types'

export const vehiclesApi = {
  /** The driver's vehicles, sorted by plate. */
  list(): Promise<Vehicle[]> {
    return apiFetch('/api/vehicles')
  },

  add(plateNumber: string, label?: string): Promise<Vehicle> {
    return apiFetch('/api/vehicles', { method: 'POST', body: JSON.stringify({ plateNumber, label }) })
  },

  remove(id: string): Promise<void> {
    return apiFetch(`/api/vehicles/${encodeURIComponent(id)}`, { method: 'DELETE' })
  },
}
