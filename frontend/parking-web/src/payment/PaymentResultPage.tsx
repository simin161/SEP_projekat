import { Link, useSearchParams } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { formatMoney } from '../common/formatMoney'
import { resultMessage } from './resultMessage'
import { usePollOrder } from './usePollOrder'

const TONE_CLASS = { success: 'success', pending: undefined, failure: 'error' } as const

/**
 * Where the PSP sends the driver back (/payment/success, /failed or /error, with ?paymentId=…).
 * The outcome comes only from the order status on the server, never from the address.
 */
export function PaymentResultPage() {
  const [searchParams] = useSearchParams()
  const paymentId = searchParams.get('paymentId') || null
  const { order, timedOut, error } = usePollOrder(paymentId)
  const message = resultMessage(order, timedOut || paymentId === null)
  const canRetry = order?.status === 'EXPIRED' || order?.status === 'FAILED'
  const showSessions = order?.status === 'COMPLETED' || (message.tone === 'pending' && timedOut)

  return (
    <>
      <h1>{message.title}</h1>
      <p className={TONE_CLASS[message.tone]} role="status">{message.text}</p>
      {message.tone === 'pending' && error !== undefined && (
        <p className="error" role="alert">{errorMessage(error)}</p>
      )}
      {order && (
        <dl className="details">
          <dt>Zona</dt>
          <dd>{order.zoneName}</dd>
          <dt>Vozilo</dt>
          <dd>{order.plateNumber}</dd>
          <dt>Iznos</dt>
          <dd>{formatMoney(order.amount, order.currency)}</dd>
        </dl>
      )}
      {showSessions && <p><Link to="/sessions">Aktivne sesije</Link></p>}
      {order && canRetry && <p><Link to={`/park/${order.zoneId}`} className="button">Pokušaj ponovo</Link></p>}
    </>
  )
}
