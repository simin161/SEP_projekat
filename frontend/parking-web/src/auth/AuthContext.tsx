import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { setUnauthorizedHandler } from '../api/http'
import { authApi, type RegisterRequest } from './authApi'
import { tokenStore } from './tokenStore'

interface AuthContextValue {
  isAuthenticated: boolean
  login(email: string, password: string): Promise<void>
  register(request: RegisterRequest): Promise<void>
  logout(): void
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [isAuthenticated, setAuthenticated] = useState(() => tokenStore.get() !== null)

  useEffect(() => {
    // apiFetch has already cleared the token; RequireAuth then sends the user to /login?next=…
    setUnauthorizedHandler(() => setAuthenticated(false))
    return () => setUnauthorizedHandler(() => {})
  }, [])

  async function login(email: string, password: string) {
    const response = await authApi.login(email, password)
    tokenStore.set(response.accessToken, response.expiresIn)
    setAuthenticated(true)
  }

  async function register(request: RegisterRequest) {
    await authApi.register(request)
    await login(request.email, request.password)
  }

  function logout() {
    tokenStore.clear()
    setAuthenticated(false)
  }

  return (
    <AuthContext.Provider value={{ isAuthenticated, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext)
  if (context === null) {
    throw new Error('useAuth must be used inside AuthProvider')
  }
  return context
}
