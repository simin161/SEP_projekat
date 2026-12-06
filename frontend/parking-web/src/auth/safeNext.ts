/** Where the user lands after login or registration when there is no (safe) `next`. */
export const HOME_PATH = '/zones'

/** Only same-site paths are allowed after login ("//evil.com" would leave the site). */
export function safeNext(next: string | null): string {
  if (next !== null && next.startsWith('/') && !next.startsWith('//')) {
    return next
  }
  return HOME_PATH
}
