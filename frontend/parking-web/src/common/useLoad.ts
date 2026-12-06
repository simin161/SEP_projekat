import { useCallback, useEffect, useState } from 'react'

export interface LoadState<T> {
  data: T | null
  error: unknown
  loading: boolean
  reload: () => void
}

/** Runs `load` on mount and on `reload()`; a result that arrives after unmount or a newer load is dropped. */
export function useLoad<T>(load: () => Promise<T>): LoadState<T> {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<unknown>(null)
  const [loading, setLoading] = useState(true)
  const [version, setVersion] = useState(0)

  useEffect(() => {
    let current = true
    load()
      .then((result) => {
        if (current) {
          setData(result)
          setError(null)
        }
      })
      .catch((e: unknown) => {
        if (current) {
          setError(e)
        }
      })
      .finally(() => {
        if (current) {
          setLoading(false)
        }
      })
    return () => {
      current = false
    }
  }, [load, version])

  const reload = useCallback(() => {
    setLoading(true)
    setVersion((v) => v + 1)
  }, [])

  return { data, error, loading, reload }
}
