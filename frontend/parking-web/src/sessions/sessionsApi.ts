import { apiFetch } from '../api/http'
import type { Page } from '../api/page'
import type { Session } from './types'

export const sessionsApi = {
  active(): Promise<Session[]> {
    return apiFetch('/api/sessions/active')
  },

  /** All the driver's sessions with their payments, newest first. */
  history(page: number): Promise<Page<Session>> {
    return apiFetch(`/api/sessions?page=${page}`)
  },
}
