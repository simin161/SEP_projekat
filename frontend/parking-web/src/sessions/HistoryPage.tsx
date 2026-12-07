import { useCallback, useState } from 'react'
import { errorMessage } from '../api/errorMessage'
import type { Page } from '../api/page'
import { formatDateTime } from '../common/formatDateTime'
import { formatMoney } from '../common/formatMoney'
import { useLoad } from '../common/useLoad'
import { ordersApi } from '../parking/ordersApi'
import type { Order } from '../parking/types'
import { sessionsApi } from './sessionsApi'
import { ORDER_STATUS_LABELS, SESSION_STATUS_LABELS } from './statusLabels'
import type { Session } from './types'

type Tab = 'sessions' | 'payments'

const TABS: Array<{ id: Tab; label: string }> = [
  { id: 'sessions', label: 'Parkiranja' },
  { id: 'payments', label: 'Plaćanja' },
]

export function HistoryPage() {
  const [tab, setTab] = useState<Tab>('sessions')

  return (
    <>
      <h1>Istorija</h1>
      <div className="tabs" role="tablist" aria-label="Istorija">
        {TABS.map(({ id, label }) => (
          <button
            key={id}
            type="button"
            role="tab"
            id={`history-tab-${id}`}
            aria-selected={tab === id}
            aria-controls={`history-panel-${id}`}
            onClick={() => setTab(id)}
          >
            {label}
          </button>
        ))}
      </div>
      <div role="tabpanel" id={`history-panel-${tab}`} aria-labelledby={`history-tab-${tab}`}>
        {tab === 'sessions' ? <SessionsTab /> : <PaymentsTab />}
      </div>
    </>
  )
}

/** Loads one page of a list at a time; starts at page 0. */
function usePagedLoad<T>(load: (page: number) => Promise<Page<T>>) {
  const [page, setPage] = useState(0)
  const loadPage = useCallback(() => load(page), [load, page])
  return { ...useLoad(loadPage), setPage }
}

function SessionsTab() {
  const { data, error, loading, setPage } = usePagedLoad(sessionsApi.history)

  return (
    <>
      {loading && <p>Učitavanje…</p>}
      {!loading && error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {data?.content.length === 0 && <p>Još nemate parkiranja.</p>}
      {data?.content.map((session) => <SessionCard key={session.id} session={session} />)}
      {data && <Pager page={data.page} disabled={loading} onChange={setPage} />}
    </>
  )
}

function SessionCard({ session }: { session: Session }) {
  const headingId = `session-${session.id}`

  return (
    <section className="card" aria-labelledby={headingId}>
      <h2 id={headingId}>{session.zoneName}</h2>
      <dl className="details">
        <dt>Vozilo</dt>
        <dd>{session.plateNumber}</dd>
        <dt>Početak</dt>
        <dd>{formatDateTime(session.startAt)}</dd>
        <dt>Kraj</dt>
        <dd>{formatDateTime(session.endAt)}</dd>
        <dt>Status</dt>
        <dd>{SESSION_STATUS_LABELS[session.displayStatus]}</dd>
      </dl>
      {session.payments.length > 0 && (
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Datum</th>
                <th>Iznos</th>
                <th>Status</th>
                <th>ID transakcije</th>
              </tr>
            </thead>
            <tbody>
              {session.payments.map((payment) => (
                <tr key={payment.orderId}>
                  <td>{payment.paidAt ? formatDateTime(payment.paidAt) : '—'}</td>
                  <td>{formatMoney(payment.amount, payment.currency)}</td>
                  <td>{ORDER_STATUS_LABELS[payment.status]}</td>
                  <td>{payment.globalTransactionId ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

function PaymentsTab() {
  const { data, error, loading, setPage } = usePagedLoad(ordersApi.list)

  return (
    <>
      {loading && <p>Učitavanje…</p>}
      {!loading && error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {data?.content.length === 0 && <p>Još nemate plaćanja.</p>}
      {data && data.content.length > 0 && (
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Datum</th>
                <th>Zona</th>
                <th>Vozilo</th>
                <th>Iznos</th>
                <th>Status</th>
                <th>ID transakcije</th>
              </tr>
            </thead>
            <tbody>
              {data.content.map((order) => <PaymentRow key={order.id} order={order} />)}
            </tbody>
          </table>
        </div>
      )}
      {data && <Pager page={data.page} disabled={loading} onChange={setPage} />}
    </>
  )
}

function PaymentRow({ order }: { order: Order }) {
  return (
    <tr>
      <td>{formatDateTime(order.createdAt)}</td>
      <td>{order.zoneName}</td>
      <td>{order.plateNumber}</td>
      <td>{formatMoney(order.amount, order.currency)}</td>
      <td>{ORDER_STATUS_LABELS[order.status]}</td>
      <td>{order.globalTransactionId ?? '—'}</td>
    </tr>
  )
}

interface PagerProps {
  page: Page<unknown>['page']
  disabled: boolean
  onChange: (page: number) => void
}

function Pager({ page, disabled, onChange }: PagerProps) {
  if (page.totalPages <= 1) {
    return null
  }
  return (
    <nav className="pager" aria-label="Stranice">
      <button
        type="button"
        className="secondary"
        disabled={disabled || page.number === 0}
        onClick={() => onChange(page.number - 1)}
      >
        Prethodna
      </button>
      <span>{`Strana ${page.number + 1} od ${page.totalPages}`}</span>
      <button
        type="button"
        className="secondary"
        disabled={disabled || page.number >= page.totalPages - 1}
        onClick={() => onChange(page.number + 1)}
      >
        Sledeća
      </button>
    </nav>
  )
}
