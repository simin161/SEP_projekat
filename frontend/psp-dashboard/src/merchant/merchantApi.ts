import { apiFetch } from '../api/http'
import type { Merchant, MerchantMethod, MerchantUrls } from '../common/merchantTypes'

export interface ApiKeyResponse {
  merchantId: string
  apiSecret: string
}

export const merchantApi = {
  profile(): Promise<Merchant> {
    return apiFetch('/api/merchant/profile')
  },

  updateSettings(urls: MerchantUrls): Promise<Merchant> {
    return apiFetch('/api/merchant/settings', { method: 'PUT', body: JSON.stringify(urls) })
  },

  methods(): Promise<MerchantMethod[]> {
    return apiFetch('/api/merchant/methods')
  },

  setMethodActive(code: string, active: boolean): Promise<MerchantMethod> {
    return apiFetch(`/api/merchant/methods/${encodeURIComponent(code)}`, {
      method: 'PUT',
      body: JSON.stringify({ active }),
    })
  },

  rotateApiKey(): Promise<ApiKeyResponse> {
    return apiFetch('/api/merchant/api-key/rotate', { method: 'POST' })
  },
}

export const MERCHANT_ERRORS: Record<string, string> = {
  'merchant.suspended': 'Vaš nalog trgovca je suspendovan. Obratite se administratoru PSP-a.',
  'method.lastActive': 'Bar jedna metoda plaćanja mora ostati uključena.',
  'method.notConfigured': 'PSP još nije podesio ovu metodu za vaš nalog. Obratite se administratoru PSP-a.',
  'method.unavailable': 'Ova metoda je trenutno nedostupna.',
  'paymentMethod.notFound': 'Metoda plaćanja ne postoji.',
}
