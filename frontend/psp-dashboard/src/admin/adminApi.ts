import { apiFetch } from '../api/http'
import type { Merchant, MerchantMethod, MerchantStatus } from '../common/merchantTypes'
import type {
  AuditLogEntry,
  AuditLogFilter,
  CreateMerchantRequest,
  CreateMerchantResponse,
  PageResponse,
  PaymentMethod,
  Plugin,
  PluginStatus,
  RegisterPluginRequest,
  RegistryView,
} from './types'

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

  plugins(): Promise<Plugin[]> {
    return apiFetch('/api/admin/plugins')
  },

  registry(): Promise<RegistryView> {
    return apiFetch('/api/admin/plugins/registry')
  },

  registerPlugin(request: RegisterPluginRequest): Promise<Plugin> {
    return apiFetch('/api/admin/plugins', { method: 'POST', body: JSON.stringify(request) })
  },

  setPluginStatus(id: string, status: PluginStatus): Promise<Plugin> {
    return apiFetch(`/api/admin/plugins/${encodeURIComponent(id)}`, { method: 'PUT', body: JSON.stringify({ status }) })
  },

  auditLogs(filter: AuditLogFilter, page: number, size: number): Promise<PageResponse<AuditLogEntry>> {
    const query = new URLSearchParams({ page: String(page), size: String(size) })
    for (const [key, value] of Object.entries(filter)) {
      if (value !== undefined && value !== '') {
        query.set(key, value)
      }
    }
    return apiFetch(`/api/admin/audit-logs?${query}`)
  },
}
