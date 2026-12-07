import type { Merchant, MerchantUrls } from '../common/merchantTypes'

export type PluginStatus = 'ACTIVE' | 'DISABLED'

export interface CreateMerchantRequest extends MerchantUrls {
  name: string
  adminEmail: string
}

export interface CreateMerchantResponse {
  merchant: Merchant
  apiSecret: string
  adminEmail: string
  temporaryPassword: string
}

export interface PaymentMethod {
  id: string
  code: string
  name: string
  currencies: string[]
  active: boolean
  pluginCode: string
  pluginStatus: PluginStatus
}
