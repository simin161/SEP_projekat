import { ApiError } from '../api/ApiError'
import { errorMessage } from '../api/errorMessage'
import { FIELD_LABELS } from './merchantLabels'

export function formError(
  error: unknown,
  byCode: Record<string, string> = {},
  labels: Record<string, string> = FIELD_LABELS,
): string {
  if (error instanceof ApiError && error.status === 400 && error.errors !== undefined && error.errors.length > 0) {
    const fields = [...new Set(error.errors.map((e) => labels[e.field] ?? e.field))]
    return `Proverite polja: ${fields.join(', ')}.`
  }
  return errorMessage(error, { 400: 'Proverite unete podatke.' }, byCode)
}
