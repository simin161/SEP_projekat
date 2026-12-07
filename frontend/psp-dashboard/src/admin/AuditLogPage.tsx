import { useCallback, useState, type FormEvent } from 'react'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { useLoad } from '../common/useLoad'
import { adminApi } from './adminApi'
import type { AuditLogEntry, AuditLogFilter, AuditResult } from './types'

const PAGE_SIZE = 20

const KNOWN_ACTIONS = [
  'LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'ACCOUNT_LOCKED', 'LOGOUT', 'PASSWORD_CHANGED', 'PASSWORD_CHANGE_FAILED',
  'MFA_SETUP_STARTED', 'MFA_ENABLED', 'MFA_CONFIRM_FAILED', 'MERCHANT_CREATED', 'MERCHANT_STATUS_CHANGED',
  'MERCHANT_METHOD_PROVIDER_SET', 'MERCHANT_METHOD_ACTIVATED', 'MERCHANT_METHOD_DEACTIVATED',
  'MERCHANT_SETTINGS_UPDATED', 'API_KEY_ROTATED', 'PLUGIN_REGISTERED', 'PLUGIN_REGISTRATION_FAILED',
  'PLUGIN_STATUS_CHANGED', 'AUDIT_LOG_VIEWED', 'SUPER_ADMIN_SEEDED',
]

interface FilterForm {
  action: string
  result: '' | AuditResult
  from: string
  to: string
}

const EMPTY_FORM: FilterForm = { action: '', result: '', from: '', to: '' }

function toIso(local: string): string | undefined {
  return local === '' ? undefined : new Date(local).toISOString()
}

export function AuditLogPage() {
  const [form, setForm] = useState<FilterForm>(EMPTY_FORM)
  const [filter, setFilter] = useState<AuditLogFilter>({})
  const [actorLabel, setActorLabel] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const load = useCallback(() => adminApi.auditLogs(filter, page, PAGE_SIZE), [filter, page])
  const { data, error, loading } = useLoad(load)

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilter({
      actor: filter.actor,
      action: form.action.trim().toUpperCase() || undefined,
      result: form.result || undefined,
      from: toIso(form.from),
      to: toIso(form.to),
    })
  }

  function reset() {
    setForm(EMPTY_FORM)
    setActorLabel(null)
    setPage(0)
    setFilter({})
  }

  function byActor(entry: AuditLogEntry) {
    if (entry.actorUserId === null) {
      return
    }
    setActorLabel(entry.actorEmail ?? entry.actorUserId)
    setPage(0)
    setFilter((current) => ({ ...current, actor: entry.actorUserId ?? undefined }))
  }

  return (
    <>
      <h1>Audit log</h1>
      <p className="hint">Svaka promena i svaka prijava, najnovije prvo. Zapisi se ne mogu menjati ni brisati; i ovaj pregled se beleži.</p>
      <form className="filters" onSubmit={apply} aria-label="Filteri">
        <div className="field">
          <label htmlFor="audit-action">Akcija</label>
          <input
            id="audit-action"
            list="audit-actions"
            value={form.action}
            onChange={(e) => setForm({ ...form, action: e.target.value })}
          />
          <datalist id="audit-actions">
            {KNOWN_ACTIONS.map((action) => <option key={action} value={action} />)}
          </datalist>
        </div>
        <div className="field">
          <label htmlFor="audit-result">Rezultat</label>
          <select
            id="audit-result"
            value={form.result}
            onChange={(e) => setForm({ ...form, result: e.target.value as FilterForm['result'] })}
          >
            <option value="">Svi</option>
            <option value="SUCCESS">Uspeh</option>
            <option value="FAILURE">Neuspeh</option>
          </select>
        </div>
        <div className="field">
          <label htmlFor="audit-from">Od</label>
          <input id="audit-from" type="datetime-local" value={form.from} onChange={(e) => setForm({ ...form, from: e.target.value })} />
        </div>
        <div className="field">
          <label htmlFor="audit-to">Do</label>
          <input id="audit-to" type="datetime-local" value={form.to} onChange={(e) => setForm({ ...form, to: e.target.value })} />
        </div>
        <div className="button-row filter-buttons">
          <button type="submit">Primeni</button>
          <button type="button" className="secondary" onClick={reset}>Poništi</button>
        </div>
      </form>
      {actorLabel !== null && (
        <p className="notice">
          Samo radnje korisnika <strong>{actorLabel}</strong>.{' '}
          <button
            type="button"
            className="secondary"
            onClick={() => {
              setActorLabel(null)
              setPage(0)
              setFilter((current) => ({ ...current, actor: undefined }))
            }}
          >
            Prikaži sve korisnike
          </button>
        </p>
      )}
      {loading && data === null && <p>Učitavanje…</p>}
      {error !== null && (
        <p className="error" role="alert">
          {errorMessage(error, { 400: 'Neispravan filter.' }, { 'auditLog.invalidRange': '„Od” mora biti pre „Do”.' })}
        </p>
      )}
      {data !== null && data.content.length === 0 && <p>Nema zapisa za izabrane filtere.</p>}
      {data !== null && data.content.length > 0 && (
        <>
          <table className="audit-table">
            <thead>
              <tr>
                <th scope="col">Vreme</th>
                <th scope="col">Korisnik</th>
                <th scope="col">Akcija</th>
                <th scope="col">Rezultat</th>
                <th scope="col">IP</th>
                <th scope="col">Detalji</th>
              </tr>
            </thead>
            <tbody>
              {data.content.map((entry) => (
                <tr key={entry.id}>
                  <td>{formatDateTime(entry.createdAt)}</td>
                  <td>
                    {entry.actorUserId === null ? (
                      <span className="hint">sistem</span>
                    ) : (
                      <button type="button" className="link-button" onClick={() => byActor(entry)}>
                        {entry.actorEmail ?? entry.actorUserId}
                      </button>
                    )}
                  </td>
                  <td>
                    {entry.action}
                    {entry.entityType && <div className="hint">{entry.entityType}</div>}
                  </td>
                  <td>
                    <span className={`status status-${entry.result === 'SUCCESS' ? 'active' : 'disabled'}`}>
                      {entry.result === 'SUCCESS' ? 'Uspeh' : 'Neuspeh'}
                    </span>
                  </td>
                  <td className="secret">{entry.sourceIp ?? '—'}</td>
                  <td className="secret">{entry.details === null ? '' : JSON.stringify(entry.details)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="pager">
            <button type="button" className="secondary" disabled={page === 0 || loading} onClick={() => setPage(page - 1)}>
              Prethodna
            </button>
            <span>Strana {data.page + 1} od {Math.max(data.totalPages, 1)} · {data.totalElements} zapisa</span>
            <button
              type="button"
              className="secondary"
              disabled={page + 1 >= data.totalPages || loading}
              onClick={() => setPage(page + 1)}
            >
              Sledeća
            </button>
          </div>
        </>
      )}
    </>
  )
}
