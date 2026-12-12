export type MerchantStatus = 'ACTIVE' | 'SUSPENDED'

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

export interface MerchantMethod {
  code: string
  name: string
  currencies: string[]
  active: boolean
  providerMerchantId: string | null
}
