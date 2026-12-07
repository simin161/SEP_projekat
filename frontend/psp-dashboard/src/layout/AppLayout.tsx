import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { homePath } from '../auth/homePath'
import type { Role } from '../auth/types'

const MENU: Record<Role, Array<{ to: string; label: string }>> = {
  SUPER_ADMIN: [
    { to: '/admin/merchants', label: 'Trgovci' },
    { to: '/admin/payment-methods', label: 'Metode plaćanja' },
    { to: '/admin/plugins', label: 'Plug-inovi' },
    { to: '/admin/audit-log', label: 'Audit log' },
  ],
  MERCHANT_ADMIN: [
    { to: '/merchant/methods', label: 'Metode plaćanja' },
    { to: '/merchant/settings', label: 'Podešavanja' },
    { to: '/merchant/api-key', label: 'API ključ' },
  ],
}

export function AppLayout() {
  const auth = useAuth()
  const navigate = useNavigate()

  async function handleLogout() {
    await auth.logout()
    navigate('/login', { replace: true })
  }

  return (
    <>
      <header className="app-header">
        <nav className="app-nav" aria-label="Glavni meni">
          <Link to={homePath(auth.scope, auth.user)} className="brand">PSP</Link>
          {auth.user !== null && auth.scope === 'FULL' && (
            <div className="nav-links">
              {MENU[auth.user.role].map((item) => (
                <NavLink key={item.to} to={item.to} className="nav-link">{item.label}</NavLink>
              ))}
            </div>
          )}
          {auth.scope !== null && (
            <div className="nav-end nav-user">
              {auth.user !== null && <span className="nav-email">{auth.user.email}</span>}
              <button type="button" className="secondary" onClick={handleLogout}>Odjavi se</button>
            </div>
          )}
        </nav>
      </header>
      <main className="container">
        <Outlet />
      </main>
    </>
  )
}
