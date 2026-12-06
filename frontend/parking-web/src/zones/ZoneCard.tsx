import { Link } from 'react-router-dom'
import { formatDurationRange, formatExtension, formatFreeHours, formatTariff } from './formatZone'
import type { Zone } from './types'

export function ZoneCard({ zone }: { zone: Zone }) {
  const headingId = `zone-${zone.id}`
  const freeHours = formatFreeHours(zone.tariffs)

  return (
    <section className="card" aria-labelledby={headingId}>
      <h2 id={headingId}>{zone.name}</h2>
      <dl className="details">
        <dt>Šifra</dt>
        <dd>{zone.code}</dd>
        <dt>Lokacija</dt>
        <dd>{zone.location}</dd>
        <dt>Valuta</dt>
        <dd>{zone.currency}</dd>
        <dt>Trajanje</dt>
        <dd>{formatDurationRange(zone.rule)}</dd>
        <dt>Cena</dt>
        <dd>
          {zone.tariffs.map((tariff) => (
            <div key={tariff.billingFrom}>{formatTariff(tariff, zone.currency)}</div>
          ))}
        </dd>
        {freeHours.length > 0 && (
          <>
            <dt>Besplatno</dt>
            <dd>
              {freeHours.map((period) => (
                <div key={period}>{period}</div>
              ))}
            </dd>
          </>
        )}
        <dt>Produženje</dt>
        <dd>{formatExtension(zone.rule)}</dd>
      </dl>
      <div className="card-actions">
        <Link to={`/park/${zone.id}`} className="button">Izaberi zonu</Link>
      </div>
    </section>
  )
}
