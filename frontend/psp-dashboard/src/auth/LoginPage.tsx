import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { RedirectHome } from './guards'

export function LoginPage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (auth.scope === 'FULL') {
    return <RedirectHome />
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const next = await auth.login(email, password)
      navigate(next, { replace: true })
    } catch (e) {
      setPassword('')
      setError(errorMessage(e, { 400: 'Proverite unete podatke.', 401: 'Pogrešan e-mail ili lozinka.' }, {
        'auth.merchantSuspended': 'Nalog trgovca je suspendovan. Obratite se administratoru PSP-a.',
      }))
      setSubmitting(false)
    }
  }

  return (
    <div className="auth-page">
      <h1>Prijava</h1>
      {auth.sessionExpired && <p className="notice" role="status">Sesija je istekla. Prijavite se ponovo.</p>}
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
            maxLength={128}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div>
          <button type="submit" disabled={submitting}>Prijavi se</button>
        </div>
      </form>
    </div>
  )
}
