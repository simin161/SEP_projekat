import { useRef, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { formatDuration } from '../common/formatDuration'
import { formatMoney } from '../common/formatMoney'
import { ordersApi } from './ordersApi'
import { redirectTo } from './redirect'
import type { Order, Quote } from './types'

interface OrderSummaryProps {
  order: Order
  /** The price the driver saw before the order froze its own amount. */
  quote: Quote
  /** The order cannot be paid any more; the driver has to start again. */
  onUnpayable: (message: string) => void
}

/** Step 2: the frozen order, and the payment that leaves for the PSP. */
export function OrderSummary({ order, quote, onUnpayable }: OrderSummaryProps) {
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // State updates are not immediate; this stops a quick second click from starting a second payment.
  const payStarted = useRef(false)
  const priceChanged = order.amount !== quote.amount || order.currency !== quote.currency

  async function handlePay() {
    if (payStarted.current) {
      return
    }
    payStarted.current = true
    setPaying(true)
    setError(null)
    try {
      const payment = await ordersApi.startPayment(order.id)
      redirectTo(payment.checkoutUrl)
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        onUnpayable('Narudžbina je istekla ili je već obrađena. Napravite novu.')
        return
      }
      if (e instanceof ApiError && e.status === 404) {
        onUnpayable('Narudžbina nije pronađena. Napravite novu.')
        return
      }
      setError(errorMessage(e, { 503: 'Servis za plaćanje trenutno nije dostupan, pokušajte ponovo.' }))
      payStarted.current = false
      setPaying(false)
    }
  }

  return (
    <section aria-labelledby="order-summary-heading">
      <h2 id="order-summary-heading">Potvrda narudžbine</h2>
      <dl className="details">
        <dt>Zona</dt>
        <dd>{order.zoneName}</dd>
        <dt>Vozilo</dt>
        <dd>{order.plateNumber}</dd>
        <dt>Trajanje</dt>
        <dd>{formatDuration(order.durationMinutes)}</dd>
        <dt>Iznos</dt>
        <dd>{formatMoney(order.amount, order.currency)}</dd>
        <dt>Rok za plaćanje</dt>
        <dd>{formatDateTime(order.expiresAt)}</dd>
      </dl>
      {priceChanged && (
        <p className="warning">
          <strong>Cena je ažurirana</strong> (okvirna cena je bila {formatMoney(quote.amount, quote.currency)}).
        </p>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      <p>
        <button type="button" disabled={paying} onClick={handlePay}>Plati</button>
      </p>
    </section>
  )
}
