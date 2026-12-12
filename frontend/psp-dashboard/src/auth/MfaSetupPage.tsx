import { QRCodeSVG } from 'qrcode.react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useAuth } from './AuthContext'
import { CodeField } from './CodeField'
import type { MfaSetupResponse } from './types'

const MFA_ERRORS: Record<string, string> = {
  'mfa.invalidCode': 'Kod nije ispravan. Sačekajte novi kod u aplikaciji i pokušajte ponovo.',
  'mfa.setupNotStarted': 'Prvo prikažite QR kod.',
}

export function MfaSetupPage() {
  const auth = useAuth()
  const navigate = useNavigate()
  const [setup, setSetup] = useState<MfaSetupResponse | null>(null)
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function start() {
    setError(null)
    setBusy(true)
    try {
      setSetup(await auth.setupMfa())
    } catch (e) {
      setError(errorMessage(e, {}, MFA_ERRORS))
    } finally {
      setBusy(false)
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const path = await auth.confirmMfa(code)
      setSetup(null)
      navigate(path, { replace: true })
    } catch (e) {
      setError(errorMessage(e, {}, MFA_ERRORS))
      setBusy(false)
    } finally {
      setCode('')
    }
  }

  return (
    <div className="auth-page">
      <h1>Dvofaktorska prijava</h1>
      <p className="step-intro">
        Uz lozinku, pri svakoj prijavi biće potreban i kod iz aplikacije Google Authenticator ili Microsoft
        Authenticator na vašem telefonu.
      </p>
      {setup === null ? (
        <>
          {error && <p className="error" role="alert">{error}</p>}
          <button type="button" onClick={start} disabled={busy}>Prikaži QR kod</button>
        </>
      ) : (
        <form className="form" onSubmit={handleSubmit}>
          <ol className="rule-list">
            <li>U aplikaciji izaberite dodavanje naloga i skenirajte QR kod.</li>
            <li>Unesite šestocifreni kod koji aplikacija prikaže.</li>
          </ol>
          <div className="qr">
            <QRCodeSVG value={setup.otpauthUri} size={200} title="QR kod za aplikaciju za autentifikaciju" />
          </div>
          <details>
            <summary>Ne možete da skenirate?</summary>
            <p className="hint">Unesite ovaj ključ ručno (vremenski zasnovan):</p>
            <p className="secret">{setup.secret}</p>
          </details>
          <CodeField id="mfa-setup-code" value={code} onChange={setCode} />
          {error && <p className="error" role="alert">{error}</p>}
          <div>
            <button type="submit" disabled={busy || code.length !== 6}>Potvrdi</button>
          </div>
        </form>
      )}
    </div>
  )
}
