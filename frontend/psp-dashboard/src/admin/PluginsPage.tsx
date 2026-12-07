import { useEffect, useRef, useState } from 'react'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { useLoad } from '../common/useLoad'
import { adminApi } from './adminApi'
import { PLUGIN_STATUS_LABELS } from './labels'
import { RegisterPluginForm } from './RegisterPluginForm'
import type { Plugin } from './types'

const REGISTRY_EVENT_DELAY_MS = 2000

export function PluginsPage() {
  const plugins = useLoad(adminApi.plugins)
  const registry = useLoad(adminApi.registry)
  const [registering, setRegistering] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const registryTimer = useRef<number | undefined>(undefined)
  const reloadRegistry = registry.reload

  useEffect(() => () => window.clearTimeout(registryTimer.current), [])

  function refresh() {
    plugins.reload()
    window.clearTimeout(registryTimer.current)
    registryTimer.current = window.setTimeout(reloadRegistry, REGISTRY_EVENT_DELAY_MS)
  }

  function handleRegistered(plugin: Plugin) {
    setRegistering(false)
    setNotice(`Plug-in „${plugin.code}” je registrovan (${plugin.methods.join(', ')}).`)
    refresh()
  }

  async function toggle(plugin: Plugin) {
    const disable = plugin.status === 'ACTIVE'
    if (disable && !window.confirm(
      `Isključiti plug-in „${plugin.code}”? Kupci više neće moći da biraju ${plugin.methods.join(', ')}; započeta plaćanja se završavaju.`,
    )) {
      return
    }
    setNotice(null)
    setActionError(null)
    setBusyId(plugin.id)
    try {
      await adminApi.setPluginStatus(plugin.id, disable ? 'DISABLED' : 'ACTIVE')
      refresh()
    } catch (e) {
      setActionError(errorMessage(e, { 404: 'Plug-in nije pronađen.' }))
    } finally {
      setBusyId(null)
    }
  }

  return (
    <>
      <div className="page-title">
        <h1>Plug-inovi</h1>
        {!registering && <button type="button" onClick={() => setRegistering(true)}>Novi plug-in</button>}
      </div>
      {notice && <p className="success" role="status">{notice}</p>}
      {registering && <RegisterPluginForm onRegistered={handleRegistered} onCancel={() => setRegistering(false)} />}
      {actionError && <p className="error" role="alert">{actionError}</p>}
      {plugins.loading && plugins.data === null && <p>Učitavanje…</p>}
      {plugins.error !== null && <p className="error" role="alert">{errorMessage(plugins.error)}</p>}
      {plugins.data !== null && (
        <table>
          <thead>
            <tr>
              <th scope="col">Šifra</th>
              <th scope="col">Metode</th>
              <th scope="col">Adresa</th>
              <th scope="col">Verzija</th>
              <th scope="col">Status</th>
              <th scope="col"><span className="visually-hidden">Akcije</span></th>
            </tr>
          </thead>
          <tbody>
            {plugins.data.map((plugin) => (
              <tr key={plugin.id}>
                <td>
                  {plugin.code}
                  <div className="hint">od {formatDateTime(plugin.registeredAt)}</div>
                </td>
                <td>{plugin.methods.join(', ')}</td>
                <td className="secret">{plugin.baseUrl}</td>
                <td>{plugin.version ?? '—'}</td>
                <td>
                  <span className={`status status-${plugin.status.toLowerCase()}`}>{PLUGIN_STATUS_LABELS[plugin.status]}</span>
                </td>
                <td>
                  <button
                    type="button"
                    className={plugin.status === 'ACTIVE' ? 'secondary' : undefined}
                    disabled={busyId === plugin.id}
                    onClick={() => toggle(plugin)}
                  >
                    {plugin.status === 'ACTIVE' ? 'Isključi' : 'Uključi'}{' '}
                    <span className="visually-hidden">{plugin.code}</span>
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {registry.data !== null && (
        <section className="card registry" aria-labelledby="registry-title">
          <h2 id="registry-title">Registar ove instance PSP-a</h2>
          <p className="hint">
            Svaka instanca drži registar u memoriji i osvežava ga preko Kafka događaja oko sekundu posle registracije ili
            isključivanja plug-ina.
          </p>
          <dl className="details">
            <dt>Instanca</dt>
            <dd className="secret">{registry.data.instanceId}</dd>
            <dt>Poslednje učitavanje</dt>
            <dd>{registry.data.loadedAt === null ? '—' : formatDateTime(registry.data.loadedAt)}</dd>
            <dt>Aktivni plug-inovi</dt>
            <dd>
              {registry.data.plugins.filter((p) => p.status === 'ACTIVE').map((p) => p.code).join(', ') || '—'}
            </dd>
          </dl>
          <div className="card-actions">
            <button type="button" className="secondary" onClick={reloadRegistry} disabled={registry.loading}>Osveži</button>
          </div>
        </section>
      )}
    </>
  )
}
