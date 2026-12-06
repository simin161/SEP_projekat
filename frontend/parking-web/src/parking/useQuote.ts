import { useEffect, useState } from 'react'
import { zonesApi } from '../zones/zonesApi'
import type { Quote } from './types'

const DEBOUNCE_MS = 300

export interface QuoteResult {
  quote?: Quote
  error?: unknown
}

/**
 * Asks the server for a price 300 ms after the zone or duration last changed.
 * Returns null while the price for the current choice is not known yet.
 */
export function useQuote(zoneId: string, durationMinutes: number): QuoteResult | null {
  const key = `${zoneId}:${durationMinutes}`
  const [result, setResult] = useState<{ key: string } & QuoteResult | null>(null)

  useEffect(() => {
    let current = true
    const timer = setTimeout(() => {
      zonesApi.quote(zoneId, durationMinutes).then(
        (quote) => current && setResult({ key, quote }),
        (error: unknown) => current && setResult({ key, error }),
      )
    }, DEBOUNCE_MS)
    return () => {
      current = false
      clearTimeout(timer)
    }
  }, [key, zoneId, durationMinutes])

  return result?.key === key ? result : null
}
