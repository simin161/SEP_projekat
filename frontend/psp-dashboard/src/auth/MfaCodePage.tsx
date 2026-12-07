import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { CodeField } from './CodeField'

export function MfaCodePage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const path = await auth.loginMfa(code)
      navigate(path, { replace: true })
    } catch (e) {
      setError(errorMessage(e, {}, {
        'auth.invalidCode': 'Kod nije ispravan ili je već iskorišćen. Sačekajte novi kod i pokušajte ponovo.',
      }))
      setSubmitting(false)
    } finally {
      setCode('')
    }
  }

  return (
    <div className="auth-page">
      <h1>Potvrda prijave</h1>
      <p className="step-intro">Unesite kod koji trenutno prikazuje aplikacija za autentifikaciju.</p>
      <form className="form" onSubmit={handleSubmit}>
        <CodeField id="mfa-code" value={code} onChange={setCode} />
        {error && <p className="error" role="alert">{error}</p>}
        <div>
          <button type="submit" disabled={submitting || code.length !== 6}>Potvrdi</button>
        </div>
      </form>
    </div>
  )
}
