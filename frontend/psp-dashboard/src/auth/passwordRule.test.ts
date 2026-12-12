import { describe, expect, it } from 'vitest'
import { passwordProblem } from './passwordRule'

describe('passwordProblem', () => {
  it('accepts 12 characters with letters and digits', () => {
    expect(passwordProblem('abcdefghij12', 'abcdefghij12')).toBeNull()
  })

  it.each([
    ['abcdefghi12', 'najmanje 12'],
    ['abcdefghijklmn', 'slovo i bar jednu cifru'],
    ['12345678901234', 'slovo i bar jednu cifru'],
    ['a1'.repeat(36) + 'x', 'predugačka'],
    ['š1'.repeat(25), 'predugačka'],
  ])('rejects %s', (password, message) => {
    expect(passwordProblem(password, password)).toContain(message)
  })

  it('rejects a confirmation that differs', () => {
    expect(passwordProblem('abcdefghij12', 'abcdefghij13')).toBe('Lozinke se ne poklapaju.')
  })
})
