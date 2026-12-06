import { useState, type FormEvent } from 'react'
import { errorMessage } from '../api/errorMessage'
import { formatDateTime } from '../common/formatDateTime'
import { formatDuration } from '../common/formatDuration'
import { formatMoney } from '../common/formatMoney'
import type { Vehicle } from '../vehicles/types'
import type { Zone } from '../zones/types'
import { durationOptions } from './durationOptions'
import { ordersApi } from './ordersApi'
import type { Order, Quote } from './types'
import { useQuote } from './useQuote'
import { ZONE_RULE_MESSAGES } from './zoneRuleMessages'

interface ParkingChoiceProps {
  zone: Zone
  vehicles: Vehicle[]
  /** Shown above the form, e.g. why the driver came back from the summary. */
  notice: string | null
  onOrdered: (order: Order, quote: Quote) => void
}

/** Step 1: vehicle and duration, with the server's price for them. */
export function ParkingChoice({ zone, vehicles, notice, onOrdered }: ParkingChoiceProps) {
  const options = durationOptions(zone.rule)
  const [vehicleId, setVehicleId] = useState(vehicles[0].id)
  const [duration, setDuration] = useState(options[0])
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const quoted = useQuote(zone.id, duration)
  const quote = quoted?.quote

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (quote === undefined) {
      return
    }
    setError(null)
    setSubmitting(true)
    try {
      const order = await ordersApi.create({ zoneId: zone.id, vehicleId, durationMinutes: duration })
      onOrdered(order, quote)
    } catch (e) {
      setError(errorMessage(e, {
        404: 'Zona ili vozilo nisu pronađeni.',
        409: 'Ovo vozilo već ima aktivnu parking sesiju.',
      }, ZONE_RULE_MESSAGES))
      setSubmitting(false)
    }
  }

  return (
    <form className="form" onSubmit={handleSubmit}>
      {notice && <p className="error" role="alert">{notice}</p>}
      <div className="field">
        <label htmlFor="park-vehicle">Vozilo</label>
        <select id="park-vehicle" value={vehicleId} onChange={(e) => setVehicleId(e.target.value)}>
          {vehicles.map((vehicle) => (
            <option key={vehicle.id} value={vehicle.id}>
              {vehicle.label ? `${vehicle.plateNumber} (${vehicle.label})` : vehicle.plateNumber}
            </option>
          ))}
        </select>
      </div>
      <div className="field">
        <label htmlFor="park-duration">Trajanje</label>
        <select id="park-duration" value={duration} onChange={(e) => setDuration(Number(e.target.value))}>
          {options.map((minutes) => (
            <option key={minutes} value={minutes}>{formatDuration(minutes)}</option>
          ))}
        </select>
      </div>

      {quoted === null && <p>Računanje cene…</p>}
      {quoted?.error !== undefined && (
        <p className="error" role="alert">{errorMessage(quoted.error, {}, ZONE_RULE_MESSAGES)}</p>
      )}
      {quote && (
        <dl className="details">
          <dt>Okvirna cena</dt>
          <dd>{formatMoney(quote.amount, quote.currency)}</dd>
          <dt>Kraj parkiranja</dt>
          <dd>{formatDateTime(quote.endAt)}</dd>
        </dl>
      )}

      {error && <p className="error" role="alert">{error}</p>}
      <div>
        <button type="submit" disabled={quote === undefined || submitting}>Nastavi</button>
      </div>
    </form>
  )
}
