/** Same rule as parking-service (RegisterRequest): 12–72 characters, at least one letter and one digit. */
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{12,72}$/
/** BCrypt limit on the server; non-ASCII characters take more than one byte. */
const MAX_BYTES = 72

export const PASSWORD_RULE_MESSAGE = 'Lozinka mora imati od 12 do 72 znaka, bar jedno slovo i bar jednu cifru.'

export function isValidPassword(password: string): boolean {
  return PASSWORD_PATTERN.test(password) && new TextEncoder().encode(password).length <= MAX_BYTES
}
