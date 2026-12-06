import { describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { ApiError } from './ApiError'
import { apiFetch, setUnauthorizedHandler } from './http'

describe('apiFetch', () => {
  it('adds bearer token', async () => {
    tokenStore.set('abc', 1800)
    const fetchMock = mockFetch(jsonResponse(200, []))

    await apiFetch('/api/vehicles')

    expect(requestOf(fetchMock, 0).headers.get('Authorization')).toBe('Bearer abc')
  })

  it('does not add a token to anonymous calls', async () => {
    tokenStore.set('abc', 1800)
    const fetchMock = mockFetch(jsonResponse(200, {}))

    await apiFetch('/api/auth/login', { method: 'POST', body: '{}' }, { anonymous: true })

    expect(requestOf(fetchMock, 0).headers.has('Authorization')).toBe(false)
  })

  it('sends JSON content type only when there is a body', async () => {
    const fetchMock = mockFetch(jsonResponse(200, {}), jsonResponse(200, {}))

    await apiFetch('/api/vehicles', { method: 'POST', body: JSON.stringify({ plateNumber: 'BG123AA' }) })
    await apiFetch('/api/vehicles')

    expect(requestOf(fetchMock, 0).headers.get('Content-Type')).toBe('application/json')
    expect(requestOf(fetchMock, 1).headers.has('Content-Type')).toBe(false)
  })

  it('returns parsed JSON', async () => {
    mockFetch(jsonResponse(200, [{ id: 'v1' }]))

    await expect(apiFetch('/api/vehicles')).resolves.toEqual([{ id: 'v1' }])
  })

  it('returns undefined for 204', async () => {
    mockFetch(jsonResponse(204))

    await expect(apiFetch('/api/vehicles/v1', { method: 'DELETE' })).resolves.toBeUndefined()
  })

  it('maps ProblemDetail to ApiError', async () => {
    mockFetch(problem(422, { code: 'DURATION_STEP', detail: 'Duration must be a multiple of 15' }))

    const error = await apiFetch('/api/zones/z1/quote?durationMinutes=20').catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 422, code: 'DURATION_STEP', detail: 'Duration must be a multiple of 15' })
  })

  it('keeps validation errors from a 400', async () => {
    mockFetch(problem(400, { errors: [{ field: 'plateNumber', message: 'invalid' }] }))

    const error = await apiFetch('/api/vehicles', { method: 'POST', body: '{}' }).catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 400, errors: [{ field: 'plateNumber', message: 'invalid' }] })
  })

  it('clears token on 401', async () => {
    tokenStore.set('abc', 1800)
    const onUnauthorized = vi.fn()
    setUnauthorizedHandler(onUnauthorized)
    mockFetch(problem(401))

    await expect(apiFetch('/api/vehicles')).rejects.toMatchObject({ status: 401 })

    expect(tokenStore.get()).toBeNull()
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  it('keeps token on 401 from an anonymous call', async () => {
    tokenStore.set('abc', 1800)
    const onUnauthorized = vi.fn()
    setUnauthorizedHandler(onUnauthorized)
    mockFetch(problem(401))

    await expect(apiFetch('/api/auth/login', { method: 'POST', body: '{}' }, { anonymous: true }))
      .rejects.toMatchObject({ status: 401 })

    expect(tokenStore.get()).toBe('abc')
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  it('turns a network failure into ApiError with status 0', async () => {
    mockFetch(new TypeError('Failed to fetch'))

    await expect(apiFetch('/api/vehicles')).rejects.toMatchObject({ status: 0 })
  })
})
