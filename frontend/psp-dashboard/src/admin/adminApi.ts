import { apiFetch } from '../api/http'
import type { Merchant, MerchantMethod, MerchantStatus } from '../common/merchantTypes'
import type { CreateMerchantRequest, CreateMerchantResponse, PaymentMethod } from './types'

const MERCHANTS = '/api/admin/merchants'

export const adminApi = {
  merchants(): Promise<Merchant[]> {
    return apiFetch(MERCHANTS)
  },

  merchant(id: string): Promise<Merchant> {
    return apiFetch(`${MERCHANTS}/${encodeURIComponent(id)}`)
  },

  createMerchant(request: CreateMerchantRequest): Promise<CreateMerchantResponse> {
    return apiFetch(MERCHANTS, { method: 'POST', body: JSON.stringify(request) })
  },

  setMerchantStatus(id: string, status: MerchantStatus): Promise<Merchant> {
    return apiFetch(`${MERCHANTS}/${encodeURIComponent(id)}/status`, { method: 'PATCH', body: JSON.stringify({ status }) })
  },

  merchantMethods(id: string): Promise<MerchantMethod[]> {
    return apiFetch(`${MERCHANTS}/${encodeURIComponent(id)}/methods`)
  },

  setProviderMerchantId(id: string, code: string, providerMerchantId: string): Promise<MerchantMethod> {
    return apiFetch(`${MERCHANTS}/${encodeURIComponent(id)}/methods/${encodeURIComponent(code)}/provider`, {
      method: 'PUT',
      body: JSON.stringify({ providerMerchantId }),
    })
  },

  paymentMethods(): Promise<PaymentMethod[]> {
    return apiFetch('/api/admin/payment-methods')
  },
}
