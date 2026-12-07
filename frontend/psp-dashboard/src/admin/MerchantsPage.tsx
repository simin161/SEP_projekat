import { useState } from 'react'
import { Link } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { MERCHANT_STATUS_LABELS } from '../common/merchantLabels'
import { OneTimeSecrets } from '../common/OneTimeSecrets'
import { useLoad } from '../common/useLoad'
import { adminApi } from './adminApi'
import { CreateMerchantForm } from './CreateMerchantForm'
import type { CreateMerchantResponse } from './types'

export function MerchantsPage() {
  const { data: merchants, error, loading, reload } = useLoad(adminApi.merchants)
  const [creating, setCreating] = useState(false)
  const [created, setCreated] = useState<CreateMerchantResponse | null>(null)

  function handleCreated(response: CreateMerchantResponse) {
    setCreating(false)
    setCreated(response)
    reload()
  }

  return (
    <>
      <div className="page-title">
        <h1>Trgovci</h1>
        {!creating && created === null && (
          <button type="button" onClick={() => setCreating(true)}>Novi trgovac</button>
        )}
      </div>
      {created !== null && (
        <OneTimeSecrets
          title={`Trgovac „${created.merchant.name}” je kreiran`}
          items={[
            { label: 'Merchant ID', value: created.merchant.merchantId },
            { label: 'API secret', value: created.apiSecret },
            { label: 'E-mail administratora', value: created.adminEmail },
            { label: 'Privremena lozinka', value: created.temporaryPassword },
          ]}
          onDone={() => setCreated(null)}
        />
      )}
      {creating && <CreateMerchantForm onCreated={handleCreated} onCancel={() => setCreating(false)} />}
      {loading && merchants === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {merchants?.length === 0 && <p>Još nema registrovanih trgovaca.</p>}
      {merchants !== null && merchants.length > 0 && (
        <table>
          <thead>
            <tr>
              <th scope="col">Naziv</th>
              <th scope="col">Merchant ID</th>
              <th scope="col">Status</th>
              <th scope="col">Kreiran</th>
            </tr>
          </thead>
          <tbody>
            {merchants.map((merchant) => (
              <tr key={merchant.id}>
                <td><Link to={`/admin/merchants/${merchant.id}`}>{merchant.name}</Link></td>
                <td className="secret">{merchant.merchantId}</td>
                <td>
                  <span className={`status status-${merchant.status.toLowerCase()}`}>
                    {MERCHANT_STATUS_LABELS[merchant.status]}
                  </span>
                </td>
                <td>{formatDateTime(merchant.createdAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
