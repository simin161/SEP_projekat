export type Scope = 'PASSWORD_CHANGE' | 'MFA_SETUP' | 'MFA_PENDING' | 'FULL'

export type Role = 'SUPER_ADMIN' | 'MERCHANT_ADMIN'

export interface LoginResponse {
  token: string
  next: Scope
}

export interface MfaSetupResponse {
  secret: string
  otpauthUri: string
}

export interface CurrentUser {
  id: string
  email: string
  role: Role
  merchantId: string | null
  scope: Scope
  mfaEnabled: boolean
}
