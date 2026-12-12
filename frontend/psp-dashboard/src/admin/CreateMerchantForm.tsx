import { useState, type FormEvent } from 'react'
import { adminApi } from './adminApi'
import { formError } from '../common/formError'
import { URL_FIELDS } from '../common/merchantLabels'
import type { CreateMerchantRequest, CreateMerchantResponse } from './types'

const EMPTY: CreateMerchantRequest = {
  name: '',
  adminEmail: '',
  webhookUrl: '',
  successUrl: '',
  failedUrl: '',
  errorUrl: '',
}

interface CreateMerchantFormProps {
  onCreated: (response: CreateMerchantResponse) => void
  onCancel: () => void
}

export function CreateMerchantForm({ onCreated, onCancel }: CreateMerchantFormProps) {
  const [form, setForm] = useState<CreateMerchantRequest>(EMPTY)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  function set(key: keyof CreateMerchantRequest, value: string) {
    setForm((current) => ({ ...current, [key]: value }))
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      const response = await adminApi.createMerchant({ ...form, name: form.name.trim(), adminEmail: form.adminEmail.trim() })
      setForm(EMPTY)
      onCreated(response)
    } catch (e) {
      setError(formError(e, { 'user.emailTaken': 'Korisnik sa ovim e-mailom već postoji.' }))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="card" aria-labelledby="create-merchant-title">
      <h2 id="create-merchant-title">Novi trgovac</h2>
      <form className="form wide-form" onSubmit={handleSubmit}>
        <div className="field">
          <label htmlFor="merchant-name">Naziv</label>
          <input id="merchant-name" required maxLength={255} value={form.name} onChange={(e) => set('name', e.target.value)} />
        </div>
        <div className="field">
          <label htmlFor="merchant-admin-email">E-mail administratora</label>
          <input
            id="merchant-admin-email"
            type="email"
            required
            maxLength={255}
            value={form.adminEmail}
            onChange={(e) => set('adminEmail', e.target.value)}
          />
          <span className="hint">Administrator dobija privremenu lozinku koju menja pri prvoj prijavi.</span>
        </div>
        {URL_FIELDS.map((field) => (
          <div className="field" key={field.key}>
            <label htmlFor={`merchant-${field.key}`}>{field.label}</label>
            <input
              id={`merchant-${field.key}`}
              type="url"
              required
              maxLength={2048}
              placeholder="https://"
              value={form[field.key]}
              onChange={(e) => set(field.key, e.target.value)}
            />
            <span className="hint">{field.hint}</span>
          </div>
        ))}
        {error && <p className="error" role="alert">{error}</p>}
        <div className="button-row">
          <button type="submit" disabled={submitting}>Kreiraj trgovca</button>
          <button type="button" className="secondary" onClick={onCancel}>Odustani</button>
        </div>
      </form>
    </section>
  )
}
