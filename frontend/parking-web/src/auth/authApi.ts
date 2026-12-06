import { apiFetch } from '../api/http'

export interface RegisterRequest {
  email: string
  fullName: string
  password: string
}

export interface RegisteredUser {
  id: string
  email: string
  fullName: string
}

export interface LoginResponse {
  accessToken: string
  tokenType: 'Bearer'
  /** Seconds. */
  expiresIn: number
}

export const authApi = {
  register(request: RegisterRequest): Promise<RegisteredUser> {
    return apiFetch('/api/auth/register', { method: 'POST', body: JSON.stringify(request) }, { anonymous: true })
  },

  login(email: string, password: string): Promise<LoginResponse> {
    return apiFetch('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) }, { anonymous: true })
  },
}
