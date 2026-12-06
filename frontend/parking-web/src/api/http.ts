import { tokenStore } from '../auth/tokenStore'
import { ApiError, type ProblemDetail } from './ApiError'

export interface ApiOptions {
  /** Public endpoint: no token is sent and a 401 does not end the login session. */
  anonymous?: boolean
}

let onUnauthorized: () => void = () => {}

/** Called after an authenticated call gets 401 and the token has been cleared. */
export function setUnauthorizedHandler(handler: () => void): void {
  onUnauthorized = handler
}

export async function apiFetch<T>(path: string, init: RequestInit = {}, options: ApiOptions = {}): Promise<T> {
  const response = await send(path, init, options)

  if (!response.ok) {
    if (response.status === 401 && !options.anonymous) {
      tokenStore.clear()
      onUnauthorized()
    }
    throw new ApiError(response.status, await readProblem(response))
  }
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

async function send(path: string, init: RequestInit, options: ApiOptions): Promise<Response> {
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (init.body !== undefined && init.body !== null) {
    headers.set('Content-Type', 'application/json')
  }
  const token = options.anonymous ? null : tokenStore.get()
  if (token !== null) {
    headers.set('Authorization', `Bearer ${token}`)
  }

  try {
    return await fetch(path, { ...init, headers })
  } catch {
    throw new ApiError(0)
  }
}

async function readProblem(response: Response): Promise<ProblemDetail> {
  try {
    return (await response.json()) as ProblemDetail
  } catch {
    return {}
  }
}
