import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { safeNext } from './safeNext'

export function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      await login(email, password)
      navigate(safeNext(searchParams.get('next')), { replace: true })
    } catch (e) {
      setError(errorMessage(e, { 401: 'Pogrešan e-mail ili lozinka.' }))
      setSubmitting(false)
    }
  }

  return (
    <div className="auth-page">
      <h1>Prijava</h1>
      <form className="form" onSubmit={handleSubmit}>
        <div className="field">
          <label htmlFor="login-email">E-mail</label>
          <input
            id="login-email"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="login-password">Lozinka</label>
          <input
            id="login-password"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div>
          <button type="submit" disabled={submitting}>Prijavi se</button>
        </div>
      </form>
      <p>
        Nemate nalog? <Link to="/register">Registrujte se</Link>
      </p>
    </div>
  )
}
