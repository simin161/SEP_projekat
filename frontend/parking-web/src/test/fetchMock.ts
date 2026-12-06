import { vi } from 'vitest'

export function jsonResponse(status: number, body?: unknown): Response {
  if (body === undefined) {
    return new Response(null, { status })
  }
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

export function problem(status: number, extra: Record<string, unknown> = {}): Response {
  return new Response(
    JSON.stringify({ type: 'about:blank', title: 'Error', status, detail: 'Server error detail', ...extra }),
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** Replaces global fetch; each call returns the next response in order. */
export function mockFetch(...responses: Array<Response | Error>) {
  const fetchMock = vi.fn<typeof fetch>()
  for (const response of responses) {
    if (response instanceof Error) {
      fetchMock.mockRejectedValueOnce(response)
    } else {
      fetchMock.mockResolvedValueOnce(response)
    }
  }
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** A new response per call, because a Response body can be read only once. */
export type RouteReply = () => Response | Error | Promise<Response>

/**
 * Replaces global fetch and answers by "METHOD url" (e.g. "GET /api/vehicles"), for pages whose
 * requests run in parallel. An array answers successive calls; its last reply repeats.
 * An unknown request fails like a network error, so the test sees it.
 */
export function mockRoutes(routes: Record<string, RouteReply | RouteReply[]>) {
  const calls = new Map<string, number>()
  const fetchMock = vi.fn<typeof fetch>(async (input, init) => {
    const key = `${init?.method ?? 'GET'} ${String(input)}`
    const route = routes[key]
    if (route === undefined) {
      throw new TypeError(`Unexpected request: ${key}`)
    }
    const count = calls.get(key) ?? 0
    calls.set(key, count + 1)
    const reply = Array.isArray(route) ? route[Math.min(count, route.length - 1)] : route
    const result = await reply()
    if (result instanceof Error) {
      throw result
    }
    return result
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

/** Requests sent so far to "METHOD url". */
export function requestsTo(fetchMock: ReturnType<typeof mockRoutes>, key: string) {
  return fetchMock.mock.calls
    .map((_, index) => requestOf(fetchMock, index))
    .filter((request) => `${request.method} ${request.url}` === key)
}

export function requestOf(fetchMock: ReturnType<typeof mockFetch>, index: number) {
  const [url, init] = fetchMock.mock.calls[index]
  return {
    url: String(url),
    method: init?.method ?? 'GET',
    headers: new Headers(init?.headers),
    body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
  }
}
