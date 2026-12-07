export type MerchantStatus = 'ACTIVE' | 'SUSPENDED'

export type PluginStatus = 'ACTIVE' | 'DISABLED'

export interface Merchant {
  id: string
  merchantId: string
  name: string
  status: MerchantStatus
  webhookUrl: string
  successUrl: string
  failedUrl: string
  errorUrl: string
  rateLimitPerMin: number
  createdAt: string
}

export interface MerchantUrls {
  webhookUrl: string
  successUrl: string
  failedUrl: string
  errorUrl: string
}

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

export interface MerchantMethod {
  code: string
  name: string
  currencies: string[]
  active: boolean
  providerMerchantId: string | null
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
