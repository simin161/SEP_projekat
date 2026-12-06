import { ApiError } from './ApiError'

export const NETWORK_ERROR_MESSAGE = 'Server nije dostupan, pokušajte ponovo.'
const UNKNOWN_ERROR_MESSAGE = 'Došlo je do greške, pokušajte ponovo.'
/** 0 = fetch failed; 502/504 = the proxy (Vite in dev, nginx in production) could not reach parking-service. */
const UNREACHABLE_STATUSES = [0, 502, 504]

/**
 * Turns an error into a Serbian message for the user.
 * Known cases come from `byCode` (ProblemDetail `code`, e.g. a 422 zone rule) and then `byStatus`;
 * anything unmapped falls back to the server's `detail`.
 */
export function errorMessage(
  error: unknown,
  byStatus: Record<number, string> = {},
  byCode: Record<string, string> = {},
): string {
  if (!(error instanceof ApiError)) {
    return UNKNOWN_ERROR_MESSAGE
  }
  if (UNREACHABLE_STATUSES.includes(error.status)) {
    return NETWORK_ERROR_MESSAGE
  }
  const codeMessage = error.code === undefined ? undefined : byCode[error.code]
  return codeMessage ?? byStatus[error.status] ?? error.detail ?? UNKNOWN_ERROR_MESSAGE
}
