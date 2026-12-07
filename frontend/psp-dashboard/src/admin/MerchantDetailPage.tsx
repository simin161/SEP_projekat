import { useCallback, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { MERCHANT_STATUS_LABELS, URL_FIELDS } from '../common/merchantLabels'
import type { Merchant } from '../common/merchantTypes'
import { useLoad } from '../common/useLoad'
import { adminApi } from './adminApi'
import { ProviderIdRow } from './ProviderIdRow'

const NOT_FOUND = { 404: 'Trgovac nije pronađen.' }

export function MerchantDetailPage() {
  const { id = '' } = useParams()
  const loadMerchant = useCallback(() => adminApi.merchant(id), [id])
  const loadMethods = useCallback(() => adminApi.merchantMethods(id), [id])
  const merchantState = useLoad(loadMerchant)
  const methodsState = useLoad(loadMethods)
  const [updated, setUpdated] = useState<Merchant | null>(null)
  const [statusError, setStatusError] = useState<string | null>(null)
  const [changingStatus, setChangingStatus] = useState(false)
  const merchant = updated ?? merchantState.data

  async function toggleStatus(current: Merchant) {
    const suspend = current.status === 'ACTIVE'
    const question = suspend
      ? `Suspendovati trgovca „${current.name}”? Njegov administrator neće moći da se prijavi ni da koristi portal.`
      : `Ponovo aktivirati trgovca „${current.name}”?`
    if (!window.confirm(question)) {
      return
    }
    setStatusError(null)
    setChangingStatus(true)
    try {
      setUpdated(await adminApi.setMerchantStatus(current.id, suspend ? 'SUSPENDED' : 'ACTIVE'))
    } catch (e) {
      setStatusError(errorMessage(e, NOT_FOUND))
    } finally {
      setChangingStatus(false)
    }
  }

  return (
    <>
      <p><Link to="/admin/merchants">← Svi trgovci</Link></p>
      {merchantState.loading && merchant === null && <p>Učitavanje…</p>}
      {merchantState.error !== null && <p className="error" role="alert">{errorMessage(merchantState.error, NOT_FOUND)}</p>}
      {merchant !== null && (
        <>
          <div className="page-title">
            <h1>{merchant.name}</h1>
            <button
              type="button"
              className={merchant.status === 'ACTIVE' ? 'danger' : undefined}
              disabled={changingStatus}
              onClick={() => toggleStatus(merchant)}
            >
              {merchant.status === 'ACTIVE' ? 'Suspenduj' : 'Aktiviraj'}
            </button>
          </div>
          {statusError && <p className="error" role="alert">{statusError}</p>}
          <section className="card" aria-label="Podaci o trgovcu">
            <dl className="details">
              <dt>Merchant ID</dt>
              <dd className="secret">{merchant.merchantId}</dd>
              <dt>Status</dt>
              <dd>
                <span className={`status status-${merchant.status.toLowerCase()}`}>
                  {MERCHANT_STATUS_LABELS[merchant.status]}
                </span>
              </dd>
              <dt>Kreiran</dt>
              <dd>{formatDateTime(merchant.createdAt)}</dd>
              {URL_FIELDS.map((field) => (
                <div key={field.key} className="detail-row">
                  <dt>{field.label}</dt>
                  <dd className="secret">{merchant[field.key]}</dd>
                </div>
              ))}
              <dt>Ograničenje zahteva</dt>
              <dd>{merchant.rateLimitPerMin} u minuti</dd>
            </dl>
          </section>
        </>
      )}
      <h2>Metode plaćanja kod banke / provajdera</h2>
      <p className="hint">
        MERCHANT_ID je oznaka pod kojom banka (ili drugi provajder) zna ovog trgovca. Trgovac može da uključi metodu tek
        kada je ovde upisan.
      </p>
      {methodsState.loading && methodsState.data === null && <p>Učitavanje…</p>}
      {methodsState.error !== null && <p className="error" role="alert">{errorMessage(methodsState.error, NOT_FOUND)}</p>}
      {methodsState.data !== null && (
        <table>
          <thead>
            <tr>
              <th scope="col">Metoda</th>
              <th scope="col">Valute</th>
              <th scope="col">Kod trgovca</th>
              <th scope="col">MERCHANT_ID kod provajdera</th>
            </tr>
          </thead>
          <tbody>
            {methodsState.data.map((method) => (
              <ProviderIdRow
                key={method.code}
                method={method}
                onSave={(code, value) => adminApi.setProviderMerchantId(id, code, value)}
              />
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
