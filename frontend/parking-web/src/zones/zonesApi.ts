import { apiFetch } from '../api/http'
import type { Quote } from '../parking/types'
import type { Zone } from './types'

export const zonesApi = {
  /** Active zones. Public: sent without a token so an expired one cannot break the list. */
  list(): Promise<Zone[]> {
    return apiFetch('/api/zones', { method: 'POST', body: JSON.stringify({ criteria: [] }) }, { anonymous: true })
  },

  /** Price for parking in the zone from now on; needs login. 422 with a `code` when a zone rule is broken. */
  quote(zoneId: string, durationMinutes: number): Promise<Quote> {
    return apiFetch(`/api/zones/${encodeURIComponent(zoneId)}/quote?durationMinutes=${durationMinutes}`)
  },
}
