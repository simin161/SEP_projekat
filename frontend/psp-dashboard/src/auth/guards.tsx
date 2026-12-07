import type { ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { useAuth } from './AuthContext'
import { homePath } from './homePath'
import type { Role, Scope } from './types'

export function RequireStep({ scope, children }: { scope: Exclude<Scope, 'FULL'>; children: ReactNode }) {
  const auth = useAuth()
  if (auth.scope !== scope) {
    return <Navigate to={homePath(auth.scope, auth.user)} replace />
  }
  return children
}

export function RequireRole({ role, children }: { role: Role; children: ReactNode }) {
  const auth = useAuth()
  if (auth.scope !== 'FULL' || auth.user?.role !== role) {
    return <Navigate to={homePath(auth.scope, auth.user)} replace />
  }
  return children
}

export function RedirectHome() {
  const auth = useAuth()
  return <Navigate to={homePath(auth.scope, auth.user)} replace />
}
