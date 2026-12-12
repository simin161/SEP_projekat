import { useState } from 'react'
import { errorMessage } from '../api/errorMessage'
import type { MerchantMethod } from '../common/merchantTypes'
import { MERCHANT_ERRORS, merchantApi } from './merchantApi'

export function MethodRow({ initial }: { initial: MerchantMethod }) {
  const [method, setMethod] = useState(initial)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const switchId = `method-${method.code}`
  const configured = method.providerMerchantId !== null

  async function toggle() {
    setError(null)
    setSaving(true)
    try {
      setMethod(await merchantApi.setMethodActive(method.code, !method.active))
    } catch (e) {
      setError(errorMessage(e, {}, MERCHANT_ERRORS))
    } finally {
      setSaving(false)
    }
  }

  return (
    <tr>
      <td>
        <label htmlFor={switchId}>{method.name}</label>
        <div className="hint">{method.currencies.join(', ')}</div>
        {!configured && !method.active && <div className="hint">Čeka podešavanje od strane PSP-a</div>}
      </td>
      <td>
        <span className={`status status-${method.active ? 'active' : 'off'}`}>
          {method.active ? 'Uključena' : 'Isključena'}
        </span>
      </td>
      <td>
        <input
          id={switchId}
          type="checkbox"
          role="switch"
          className="switch"
          checked={method.active}
          disabled={saving || (!configured && !method.active)}
          onChange={toggle}
        />
        {error && <p className="error" role="alert">{error}</p>}
      </td>
    </tr>
  )
}
