import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { PASSWORD_ERRORS, PASSWORD_RULES, passwordProblem } from './passwordRule'

export function ChangePasswordPage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const problem = passwordProblem(next, confirmation)
    if (problem !== null) {
      setError(problem)
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      const path = await auth.changePassword(current, next)
      navigate(path, { replace: true })
    } catch (e) {
      setError(errorMessage(e, {}, PASSWORD_ERRORS))
      setSubmitting(false)
    } finally {
      setCurrent('')
      setNext('')
      setConfirmation('')
    }
  }

  return (
    <div className="auth-page">
      <h1>Promena lozinke</h1>
      <p className="step-intro">Pre prvog korišćenja morate zameniti privremenu lozinku svojom.</p>
      <form className="form" onSubmit={handleSubmit}>
        <div className="field">
          <label htmlFor="current-password">Trenutna (privremena) lozinka</label>
          <input
            id="current-password"
            type="password"
            autoComplete="current-password"
            required
            maxLength={128}
            value={current}
            onChange={(e) => setCurrent(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="new-password">Nova lozinka</label>
          <input
            id="new-password"
            type="password"
            autoComplete="new-password"
            required
            aria-describedby="password-rules"
            value={next}
            onChange={(e) => setNext(e.target.value)}
          />
          <ul id="password-rules" className="rule-list">
            {PASSWORD_RULES.map((rule) => <li key={rule}>{rule}</li>)}
          </ul>
        </div>
        <div className="field">
          <label htmlFor="confirm-password">Ponovite novu lozinku</label>
          <input
            id="confirm-password"
            type="password"
            autoComplete="new-password"
            required
            value={confirmation}
            onChange={(e) => setConfirmation(e.target.value)}
          />
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div>
          <button type="submit" disabled={submitting}>Promeni lozinku</button>
        </div>
      </form>
    </div>
  )
}
