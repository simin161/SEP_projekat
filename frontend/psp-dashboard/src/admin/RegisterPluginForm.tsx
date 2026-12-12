import { useState, type FormEvent } from 'react'
import { formError } from '../common/formError'
import { adminApi } from './adminApi'
import type { Plugin } from './types'

const PLUGIN_FIELDS: Record<string, string> = {
  code: 'Šifra',
  baseUrl: 'Adresa plug-ina',
  certFingerprint: 'Otisak sertifikata',
}

const PLUGIN_ERRORS: Record<string, string> = {
  'plugin.codeTaken': 'Plug-in sa ovom šifrom je već registrovan.',
  'method.codeTaken': 'Plug-in nudi metodu plaćanja koju već pruža drugi plug-in.',
  'plugin.unreachable': 'Plug-in se nije javio na /capabilities. Ništa nije sačuvano — proverite da li radi i da li je adresa tačna.',
  'plugin.invalidContract': 'Odgovor plug-ina na /capabilities nije ispravan. Ništa nije sačuvano.',
}

interface RegisterPluginFormProps {
  onRegistered: (plugin: Plugin) => void
  onCancel: () => void
}

export function RegisterPluginForm({ onRegistered, onCancel }: RegisterPluginFormProps) {
  const [code, setCode] = useState('')
  const [baseUrl, setBaseUrl] = useState('')
  const [fingerprint, setFingerprint] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const plugin = await adminApi.registerPlugin({
        code: code.trim(),
        baseUrl: baseUrl.trim(),
        certFingerprint: fingerprint.trim() === '' ? undefined : fingerprint.trim(),
      })
      onRegistered(plugin)
    } catch (e) {
      setError(formError(e, PLUGIN_ERRORS, PLUGIN_FIELDS))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="card" aria-labelledby="register-plugin-title">
      <h2 id="register-plugin-title">Novi plug-in</h2>
      <p className="hint">
        PSP poziva <code>GET {'{adresa}'}/capabilities</code> i čuva plug-in i njegove metode samo ako odgovor odgovara
        ugovoru. Sve instance PSP-a ga dobijaju bez restarta.
      </p>
      <form className="form wide-form" onSubmit={handleSubmit}>
        <div className="field">
          <label htmlFor="plugin-code">Šifra</label>
          <input
            id="plugin-code"
            required
            pattern="[a-z][a-z0-9\-]{1,63}"
            placeholder="npr. payoneer"
            value={code}
            onChange={(e) => setCode(e.target.value)}
          />
          <span className="hint">Mala slova, cifre i crtice.</span>
        </div>
        <div className="field">
          <label htmlFor="plugin-base-url">Adresa plug-ina</label>
          <input
            id="plugin-base-url"
            type="url"
            required
            maxLength={2048}
            placeholder="https://"
            value={baseUrl}
            onChange={(e) => setBaseUrl(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="plugin-fingerprint">Otisak sertifikata (opciono)</label>
          <input
            id="plugin-fingerprint"
            placeholder="SHA-256, npr. AB:CD:…"
            value={fingerprint}
            onChange={(e) => setFingerprint(e.target.value)}
          />
          <span className="hint">SHA-256 otisak mTLS sertifikata plug-ina.</span>
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="button-row">
          <button type="submit" disabled={submitting}>{submitting ? 'Proveravam plug-in…' : 'Registruj plug-in'}</button>
          <button type="button" className="secondary" onClick={onCancel}>Odustani</button>
        </div>
      </form>
    </section>
  )
}
