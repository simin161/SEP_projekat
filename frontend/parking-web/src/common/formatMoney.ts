/** Display only: amounts come from the server and are never calculated in the browser. */
export function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('sr-Latn-RS', {
    style: 'currency',
    currency,
    // Fixed, because browsers' locale data gives RSD 0 decimals and would round 1234.50 to "1.235 RSD".
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(amount)
}
