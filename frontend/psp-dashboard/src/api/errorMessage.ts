import { ApiError } from './ApiError'

export const NETWORK_ERROR_MESSAGE = 'Server nije dostupan, pokušajte ponovo.'
const UNKNOWN_ERROR_MESSAGE = 'Došlo je do greške, pokušajte ponovo.'
const UNREACHABLE_STATUSES = [0, 502, 504]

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
