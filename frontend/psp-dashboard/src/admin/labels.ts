import type { MerchantStatus, PluginStatus } from './types'

export const MERCHANT_STATUS_LABELS: Record<MerchantStatus, string> = {
  ACTIVE: 'Aktivan',
  SUSPENDED: 'Suspendovan',
}

export const PLUGIN_STATUS_LABELS: Record<PluginStatus, string> = {
  ACTIVE: 'Aktivan',
  DISABLED: 'Isključen',
}

export const URL_FIELDS = [
  { key: 'webhookUrl', label: 'Webhook URL', hint: 'Adresa na koju PSP šalje obaveštenja o plaćanju' },
  { key: 'successUrl', label: 'URL za uspešno plaćanje', hint: 'Kupac se vraća ovde posle uspešnog plaćanja' },
  { key: 'failedUrl', label: 'URL za neuspešno plaćanje', hint: 'Kupac se vraća ovde kada plaćanje ne uspe' },
  { key: 'errorUrl', label: 'URL za grešku', hint: 'Kupac se vraća ovde kada dođe do greške' },
] as const

export const FIELD_LABELS: Record<string, string> = {
  name: 'Naziv',
  adminEmail: 'E-mail administratora',
  ...Object.fromEntries(URL_FIELDS.map((field) => [field.key, field.label])),
}
