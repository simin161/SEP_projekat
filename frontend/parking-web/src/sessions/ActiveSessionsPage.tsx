import { useEffect } from 'react'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { useLoad } from '../common/useLoad'
import { formatRemaining } from './formatRemaining'
import { sessionsApi } from './sessionsApi'
import type { Session } from './types'
import { useCountdown } from './useCountdown'

const RELOAD_INTERVAL_MS = 60_000
/** Same default as the expiry notice in the specification. */
const ENDING_SOON_SECONDS = 5 * 60

export function ActiveSessionsPage() {
  const { data: sessions, error, loading, reload } = useLoad(sessionsApi.active)

  // The countdown is only for display; the server's remaining time is fetched again every minute.
  useEffect(() => {
    const timer = setInterval(reload, RELOAD_INTERVAL_MS)
    return () => clearInterval(timer)
  }, [reload])

  return (
    <>
      <h1>Aktivne sesije</h1>
      {loading && sessions === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {sessions?.length === 0 && <p>Nemate aktivnih parkiranja.</p>}
      {sessions && sessions.length > 0 && (
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>Zona</th>
                <th>Vozilo</th>
                <th>Ističe</th>
                <th>Preostalo</th>
              </tr>
            </thead>
            <tbody>
              {sessions.map((session) => <SessionRow key={session.id} session={session} onEnded={reload} />)}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}

function SessionRow({ session, onEnded }: { session: Session; onEnded: () => void }) {
  const left = useCountdown(session.remainingSeconds)
  const endingSoon = left > 0 && left < ENDING_SOON_SECONDS

  // Ended on screen: ask the server what is active now (it may have been extended).
  useEffect(() => {
    if (left === 0 && session.remainingSeconds > 0) {
      onEnded()
    }
  }, [left, session.remainingSeconds, onEnded])

  return (
    <tr className={endingSoon ? 'ending-soon' : undefined}>
      <td>{session.zoneName}</td>
      <td>{session.plateNumber}</td>
      <td>{formatDateTime(session.endAt)}</td>
      <td>
        <span>{formatRemaining(left)}</span>
        {endingSoon && <> <strong className="warning">Ističe uskoro</strong></>}
      </td>
    </tr>
  )
}
