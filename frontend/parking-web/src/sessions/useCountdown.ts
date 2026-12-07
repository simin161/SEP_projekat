import { useEffect, useState } from 'react'

/**
 * Seconds left, counted down every second from the server's value to 0. Display only:
 * the server value is the truth, and a new one (after a reload) starts the count again.
 */
export function useCountdown(remainingSeconds: number): number {
  const [start, setStart] = useState(remainingSeconds)
  const [left, setLeft] = useState(remainingSeconds)

  // A new server value replaces the local count right away, during render.
  if (start !== remainingSeconds) {
    setStart(remainingSeconds)
    setLeft(remainingSeconds)
  }

  useEffect(() => {
    if (start <= 0) {
      return
    }
    // Measured against the clock, so a slow or throttled timer does not make the count drift.
    const end = Date.now() + start * 1000
    const timer = setInterval(() => {
      const next = Math.max(0, Math.ceil((end - Date.now()) / 1000))
      setLeft(next)
      if (next === 0) {
        clearInterval(timer)
      }
    }, 1000)
    return () => clearInterval(timer)
  }, [start])

  return left
}
