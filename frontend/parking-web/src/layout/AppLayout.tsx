import { startTransition } from 'react'
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { HOME_PATH } from '../auth/safeNext'

export function AppLayout() {
  const { isAuthenticated } = useAuth()

  return (
    <>
      <header className="app-header">
        <nav className="app-nav" aria-label="Glavni meni">
          <Link to={HOME_PATH} className="brand">Parking Servis</Link>
          {isAuthenticated ? <DriverMenu /> : <VisitorMenu />}
        </nav>
      </header>
      <main className="container">
        <Outlet />
      </main>
    </>
  )
}

function DriverMenu() {
  const { logout } = useAuth()
  const navigate = useNavigate()

  function handleLogout() {
    // React Router navigates inside a transition; logging out in the same transition keeps
    // RequireAuth from redirecting to /login?next=… before the navigation lands.
    startTransition(() => {
      logout()
      navigate('/login', { replace: true })
    })
  }

  return (
    <>
      {/* One group, centered in the header. */}
      <div className="nav-links">
        <NavLink to="/zones" className="nav-link">Zone</NavLink>
        <NavLink to="/vehicles" className="nav-link">Vozila</NavLink>
        <NavLink to="/sessions" className="nav-link">Aktivne sesije</NavLink>
        <NavLink to="/history" className="nav-link">Istorija</NavLink>
      </div>
      <button type="button" className="secondary nav-end" onClick={handleLogout}>Odjavi se</button>
    </>
  )
}

function VisitorMenu() {
  return (
    // One group, so on a narrow screen both stay together at the right.
    <div className="nav-end nav-group">
      <NavLink to="/login" className="button-secondary">Prijava</NavLink>
      <NavLink to="/register" className="button-secondary">Registracija</NavLink>
    </div>
  )
}
