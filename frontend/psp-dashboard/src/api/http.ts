import { tokenStore } from '../auth/tokenStore'
import { ApiError, type ProblemDetail } from './ApiError'

export interface ApiOptions {
  anonymous?: boolean
}

const SESSION_GONE_CODE = 'auth.unauthenticated'

let onSessionGone: () => void = () => {}

export function setSessionGoneHandler(handler: () => void): void {
  onSessionGone = handler
}

export async function apiFetch<T>(path: string, init: RequestInit = {}, options: ApiOptions = {}): Promise<T> {
  const response = await send(path, init, options)

  if (!response.ok) {
    const problem = await readProblem(response)
    if (response.status === 401 && !options.anonymous && problem.code === SESSION_GONE_CODE) {
      tokenStore.clear()
      onSessionGone()
    }
    throw new ApiError(response.status, problem)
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
