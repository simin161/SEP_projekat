import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { isValidPassword, PASSWORD_RULE_MESSAGE } from './passwordRule'
import { HOME_PATH } from './safeNext'

export function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!isValidPassword(password)) {
      setError(PASSWORD_RULE_MESSAGE)
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      await register({ email, fullName, password })
      navigate(HOME_PATH, { replace: true })
    } catch (e) {
      setError(errorMessage(e, {
        400: 'Proverite unete podatke.',
        409: 'Nalog sa ovim e-mailom već postoji.',
      }))
      setSubmitting(false)
    }
  }

  return (
    <div className="auth-page">
      <h1>Registracija</h1>
      <form className="form" onSubmit={handleSubmit}>
        <div className="field">
          <label htmlFor="register-full-name">Ime i prezime</label>
          <input
            id="register-full-name"
            autoComplete="name"
            required
            maxLength={100}
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="register-email">E-mail</label>
          <input
            id="register-email"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="register-password">Lozinka</label>
          <input
            id="register-password"
            type="password"
            autoComplete="new-password"
            required
            aria-describedby="register-password-hint"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <span id="register-password-hint" className="hint">
            Od 12 do 72 znaka, bar jedno slovo i bar jedna cifra.
          </span>
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div>
          <button type="submit" disabled={submitting}>Registruj se</button>
        </div>
      </form>
      <p>
        Već imate nalog? <Link to="/login">Prijavite se</Link>
      </p>
    </div>
  )
}
