const twoDigits = (n: number) => String(n).padStart(2, '0')

/** 3900 → "1 h 05 min", 249 → "4 min 09 s", 59 → "59 s", 0 → "isteklo". */
export function formatRemaining(seconds: number): string {
  if (seconds <= 0) {
    return 'isteklo'
  }
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const rest = seconds % 60
  if (hours > 0) {
    return `${hours} h ${twoDigits(minutes)} min`
  }
  if (minutes > 0) {
    return `${minutes} min ${twoDigits(rest)} s`
  }
  return `${rest} s`
}
