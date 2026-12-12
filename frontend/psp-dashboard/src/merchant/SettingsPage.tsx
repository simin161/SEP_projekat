import { useState, type FormEvent } from 'react'
import { errorMessage } from '../api/errorMessage'
import { formError } from '../common/formError'
import { MERCHANT_STATUS_LABELS, URL_FIELDS } from '../common/merchantLabels'
import type { Merchant, MerchantUrls } from '../common/merchantTypes'
import { useLoad } from '../common/useLoad'
import { MERCHANT_ERRORS, merchantApi } from './merchantApi'

export function SettingsPage() {
  const { data: profile, error, loading } = useLoad(merchantApi.profile)

  return (
    <>
      <h1>Podešavanja</h1>
      {loading && profile === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error, {}, MERCHANT_ERRORS)}</p>}
      {profile !== null && <SettingsForm profile={profile} />}
    </>
  )
}

function SettingsForm({ profile }: { profile: Merchant }) {
  const [urls, setUrls] = useState<MerchantUrls>({
    webhookUrl: profile.webhookUrl,
    successUrl: profile.successUrl,
    failedUrl: profile.failedUrl,
    errorUrl: profile.errorUrl,
  })
  const [message, setMessage] = useState<{ kind: 'error' | 'ok'; text: string } | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setMessage(null)
    setSaving(true)
    try {
      const saved = await merchantApi.updateSettings(urls)
      setUrls({ webhookUrl: saved.webhookUrl, successUrl: saved.successUrl, failedUrl: saved.failedUrl, errorUrl: saved.errorUrl })
      setMessage({ kind: 'ok', text: 'Podešavanja su sačuvana.' })
    } catch (e) {
      setMessage({ kind: 'error', text: formError(e, MERCHANT_ERRORS) })
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <section className="card" aria-label="Podaci o trgovcu">
        <dl className="details">
          <dt>Naziv</dt>
          <dd>{profile.name}</dd>
          <dt>Merchant ID</dt>
          <dd className="secret">{profile.merchantId}</dd>
          <dt>Status</dt>
          <dd>
            <span className={`status status-${profile.status.toLowerCase()}`}>{MERCHANT_STATUS_LABELS[profile.status]}</span>
          </dd>
        </dl>
      </section>
      <h2>Adrese za obaveštenja i povratak kupca</h2>
      <form className="form wide-form" onSubmit={handleSubmit}>
        {URL_FIELDS.map((field) => (
          <div className="field" key={field.key}>
            <label htmlFor={`settings-${field.key}`}>{field.label}</label>
            <input
              id={`settings-${field.key}`}
              type="url"
              required
              maxLength={2048}
              value={urls[field.key]}
              onChange={(e) => setUrls((current) => ({ ...current, [field.key]: e.target.value }))}
            />
            <span className="hint">{field.hint}</span>
          </div>
        ))}
        {message && (
          <p className={message.kind === 'error' ? 'error' : 'success'} role={message.kind === 'error' ? 'alert' : 'status'}>
            {message.text}
          </p>
        )}
        <div>
          <button type="submit" disabled={saving}>Sačuvaj</button>
        </div>
      </form>
    </>
  )
}
