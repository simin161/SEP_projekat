const BELGRADE = new Intl.DateTimeFormat('sr-Latn-RS', {
  timeZone: 'Europe/Belgrade',
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** Server times are ISO-8601 UTC; drivers see Belgrade time, e.g. "24.11.2026. 20:30". */
export function formatDateTime(iso: string): string {
  return BELGRADE.format(new Date(iso))
}
