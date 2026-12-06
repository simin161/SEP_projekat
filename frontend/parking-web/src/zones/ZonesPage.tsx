import { errorMessage } from '../api/errorMessage'
import { useLoad } from '../common/useLoad'
import { ZoneCard } from './ZoneCard'
import { zonesApi } from './zonesApi'

export function ZonesPage() {
  const { data: zones, error, loading } = useLoad(zonesApi.list)

  return (
    <>
      {/* Visible in the menu already; kept for screen readers as the page's main heading. */}
      <h1 className="visually-hidden">Zone</h1>
      {loading && <p>Učitavanje…</p>}
      {!loading && error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {!loading && zones?.length === 0 && <p>Trenutno nema aktivnih zona.</p>}
      {zones?.map((zone) => <ZoneCard key={zone.id} zone={zone} />)}
    </>
  )
}
