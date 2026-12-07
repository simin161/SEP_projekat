import { useState, type FormEvent } from 'react'
import { formError } from '../common/formError'
import type { MerchantMethod } from '../common/merchantTypes'

interface ProviderIdRowProps {
  method: MerchantMethod
  onSave: (code: string, providerMerchantId: string) => Promise<MerchantMethod>
}

type RowMessage = { kind: 'error' | 'ok'; text: string }

export function ProviderIdRow({ method, onSave }: ProviderIdRowProps) {
  const [value, setValue] = useState(method.providerMerchantId ?? '')
  const [saved, setSaved] = useState(method.providerMerchantId ?? '')
  const [message, setMessage] = useState<RowMessage | null>(null)
  const [saving, setSaving] = useState(false)
  const inputId = `provider-${method.code}`

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setMessage(null)
    setSaving(true)
    try {
      const updated = await onSave(method.code, value.trim())
      setValue(updated.providerMerchantId ?? '')
      setSaved(updated.providerMerchantId ?? '')
      setMessage({ kind: 'ok', text: 'Sačuvano.' })
    } catch (e) {
      setMessage({ kind: 'error', text: formError(e, { 'paymentMethod.notFound': 'Metoda plaćanja ne postoji.' }) })
    } finally {
      setSaving(false)
    }
  }

  return (
    <tr>
      <td>
        {method.name}
        <div className="hint">{method.code}</div>
      </td>
      <td>{method.currencies.join(', ')}</td>
      <td>{method.active ? 'Uključena' : 'Isključena'}</td>
      <td>
        <form className="inline-form" onSubmit={handleSubmit}>
          <label htmlFor={inputId} className="visually-hidden">MERCHANT_ID za {method.name}</label>
          <input
            id={inputId}
            required
            maxLength={255}
            placeholder="npr. PARKING-001"
            value={value}
            onChange={(e) => setValue(e.target.value)}
          />
          <button type="submit" className="secondary" disabled={saving || value.trim() === '' || value.trim() === saved}>
            Sačuvaj
          </button>
        </form>
        {message && (
          <p className={message.kind === 'error' ? 'error' : 'success'} role={message.kind === 'error' ? 'alert' : 'status'}>
            {message.text}
          </p>
        )}
      </td>
    </tr>
  )
}
