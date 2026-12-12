import { apiFetch } from '../api/http'
import type { CurrentUser, LoginResponse, MfaSetupResponse } from './types'

function post<T>(path: string, body?: unknown, anonymous = false): Promise<T> {
  return apiFetch(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }, { anonymous })
}

export const authApi = {
  login(email: string, password: string): Promise<LoginResponse> {
    return post('/api/auth/login', { email, password }, true)
  },

  changePassword(currentPassword: string, newPassword: string): Promise<LoginResponse> {
    return post('/api/auth/password', { currentPassword, newPassword })
  },

  setupMfa(): Promise<MfaSetupResponse> {
    return post('/api/auth/mfa/setup')
  },

  confirmMfa(code: string): Promise<LoginResponse> {
    return post('/api/auth/mfa/confirm', { code })
  },

  loginMfa(code: string): Promise<LoginResponse> {
    return post('/api/auth/login/mfa', { code })
  },

  me(): Promise<CurrentUser> {
    return apiFetch('/api/auth/me')
  },

  logout(): Promise<void> {
    return post('/api/auth/logout')
  },
}
