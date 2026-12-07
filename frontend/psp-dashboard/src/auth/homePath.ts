import type { CurrentUser, Scope } from './types'

export const LOGIN_PATH = '/login'

const STEP_PATHS: Record<Exclude<Scope, 'FULL'>, string> = {
  PASSWORD_CHANGE: '/password',
  MFA_SETUP: '/mfa/setup',
  MFA_PENDING: '/mfa',
}

export function homePath(scope: Scope | null, user: CurrentUser | null): string {
  if (scope === null) {
    return LOGIN_PATH
  }
  if (scope !== 'FULL') {
    return STEP_PATHS[scope]
  }
  if (user === null) {
    return LOGIN_PATH
  }
  return user.role === 'SUPER_ADMIN' ? '/admin/merchants' : '/merchant/methods'
}
