const TOKEN_KEY = 'parking.accessToken'
const EXPIRES_AT_KEY = 'parking.accessTokenExpiresAt'

/** Keeps the access token in sessionStorage (lives until the tab is closed). An expired token counts as missing. */
export const tokenStore = {
  get(): string | null {
    const token = sessionStorage.getItem(TOKEN_KEY)
    const expiresAt = Number(sessionStorage.getItem(EXPIRES_AT_KEY))
    if (token === null || !(Date.now() < expiresAt)) {
      tokenStore.clear()
      return null
    }
    return token
  },

  set(token: string, expiresInSeconds: number): void {
    sessionStorage.setItem(TOKEN_KEY, token)
    sessionStorage.setItem(EXPIRES_AT_KEY, String(Date.now() + expiresInSeconds * 1000))
  },

  clear(): void {
    sessionStorage.removeItem(TOKEN_KEY)
    sessionStorage.removeItem(EXPIRES_AT_KEY)
  },
}
