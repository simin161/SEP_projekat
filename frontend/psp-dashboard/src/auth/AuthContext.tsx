import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { setSessionGoneHandler } from '../api/http'
import { authApi } from './authApi'
import { homePath } from './homePath'
import { tokenStore } from './tokenStore'
import type { CurrentUser, LoginResponse, MfaSetupResponse, Scope } from './types'

interface AuthContextValue {
  scope: Scope | null
  user: CurrentUser | null
  sessionExpired: boolean
  login(email: string, password: string): Promise<string>
  changePassword(currentPassword: string, newPassword: string): Promise<string>
  setupMfa(): Promise<MfaSetupResponse>
  confirmMfa(code: string): Promise<string>
  loginMfa(code: string): Promise<string>
  logout(): Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [scope, setScope] = useState<Scope | null>(null)
  const [user, setUser] = useState<CurrentUser | null>(null)
  const [sessionExpired, setSessionExpired] = useState(false)

  useEffect(() => {
    setSessionGoneHandler(() => {
      setScope(null)
      setUser(null)
      setSessionExpired(true)
    })
    return () => setSessionGoneHandler(() => {})
  }, [])

  async function enter(response: LoginResponse): Promise<string> {
    tokenStore.set(response.token)
    setSessionExpired(false)
    const current = response.next === 'FULL' ? await authApi.me() : null
    setUser(current)
    setScope(response.next)
    return homePath(response.next, current)
  }

  async function logout() {
    await authApi.logout().catch(() => undefined)
    tokenStore.clear()
    setScope(null)
    setUser(null)
  }

  const value: AuthContextValue = {
    scope,
    user,
    sessionExpired,
    login: async (email, password) => enter(await authApi.login(email, password)),
    changePassword: async (current, next) => enter(await authApi.changePassword(current, next)),
    setupMfa: () => authApi.setupMfa(),
    confirmMfa: async (code) => enter(await authApi.confirmMfa(code)),
    loginMfa: async (code) => enter(await authApi.loginMfa(code)),
    logout,
  }

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (context === null) {
    throw new Error('useAuth must be used inside AuthProvider')
  }
  return context
}
