const MIN_LENGTH = 12
const MAX_BYTES = 72

export const PASSWORD_RULES = [
  'najmanje 12 znakova (najviše 72 bajta)',
  'bar jedno slovo i bar jednu cifru',
  'različita od poslednje 4 lozinke',
]

export function passwordProblem(password: string, confirmation: string): string | null {
  if (password.length < MIN_LENGTH) {
    return 'Lozinka mora imati najmanje 12 znakova.'
  }
  if (new TextEncoder().encode(password).length > MAX_BYTES) {
    return 'Lozinka je predugačka (najviše 72 bajta).'
  }
  if (!/\p{L}/u.test(password) || !/\p{Nd}/u.test(password)) {
    return 'Lozinka mora sadržati bar jedno slovo i bar jednu cifru.'
  }
  if (password !== confirmation) {
    return 'Lozinke se ne poklapaju.'
  }
  return null
}

export const PASSWORD_ERRORS: Record<string, string> = {
  'password.currentIncorrect': 'Trenutna lozinka nije tačna.',
  'password.tooShort': 'Lozinka mora imati najmanje 12 znakova.',
  'password.tooLong': 'Lozinka je predugačka (najviše 72 bajta).',
  'password.lettersAndDigits': 'Lozinka mora sadržati bar jedno slovo i bar jednu cifru.',
  'password.recentlyUsed': 'Nova lozinka mora biti različita od poslednje 4 lozinke.',
}
