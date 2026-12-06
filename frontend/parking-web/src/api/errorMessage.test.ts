import { describe, expect, it } from 'vitest'
import { ApiError } from './ApiError'
import { errorMessage, NETWORK_ERROR_MESSAGE } from './errorMessage'

describe('errorMessage', () => {
  it('uses the Serbian text mapped for the status', () => {
    expect(errorMessage(new ApiError(409, { detail: 'Email already registered' }), { 409: 'Zauzeto.' }))
      .toBe('Zauzeto.')
  })

  it('prefers the Serbian text mapped for the code', () => {
    const error = new ApiError(422, { code: 'FREE_PERIOD', detail: 'Parking is free' })

    expect(errorMessage(error, { 422: 'Pravilo zone.' }, { FREE_PERIOD: 'Besplatno.' })).toBe('Besplatno.')
  })

  it('uses the status text when the code is not mapped', () => {
    const error = new ApiError(422, { code: 'SOMETHING_NEW', detail: 'New rule' })

    expect(errorMessage(error, { 422: 'Pravilo zone.' }, { FREE_PERIOD: 'Besplatno.' })).toBe('Pravilo zone.')
  })

  it('falls back to detail for an unmapped status', () => {
    expect(errorMessage(new ApiError(404, { detail: 'Not found' }))).toBe('Not found')
  })

  it.each([0, 502, 504])('treats status %i as an unreachable server', (status) => {
    expect(errorMessage(new ApiError(status))).toBe(NETWORK_ERROR_MESSAGE)
  })

  it('has a generic text for anything else', () => {
    expect(errorMessage(new Error('boom'))).toBe('Došlo je do greške, pokušajte ponovo.')
  })
})
