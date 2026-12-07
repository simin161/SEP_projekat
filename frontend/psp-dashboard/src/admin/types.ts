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

export interface Plugin {
  id: string
  code: string
  baseUrl: string
  certFingerprint: string | null
  version: string | null
  status: PluginStatus
  registeredAt: string
  methods: string[]
}

export interface RegisterPluginRequest {
  code: string
  baseUrl: string
  certFingerprint?: string
}

export interface RegistryView {
  instanceId: string
  loadedAt: string | null
  plugins: Array<{ code: string; status: PluginStatus; methods: string[] }>
}

export type AuditResult = 'SUCCESS' | 'FAILURE'

export interface AuditLogEntry {
  id: number
  createdAt: string
  actorUserId: string | null
  actorEmail: string | null
  actorType: 'USER' | 'SERVICE'
  action: string
  entityType: string | null
  entityId: string | null
  result: AuditResult
  sourceIp: string | null
  details: Record<string, unknown> | null
}

export interface AuditLogFilter {
  actor?: string
  action?: string
  result?: AuditResult
  from?: string
  to?: string
}

export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

