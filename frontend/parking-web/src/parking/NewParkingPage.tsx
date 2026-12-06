import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { errorMessage } from '../api/errorMessage'
import { useLoad } from '../common/useLoad'
import { vehiclesApi } from '../vehicles/vehiclesApi'
import { zonesApi } from '../zones/zonesApi'
import { OrderSummary } from './OrderSummary'
import { ParkingChoice } from './ParkingChoice'
import type { Order, Quote } from './types'

/** Parking in the zone chosen on the zones page: choose, confirm the frozen order, pay. */
export function NewParkingPage() {
  const { zoneId } = useParams()
  const zones = useLoad(zonesApi.list)
  const vehicles = useLoad(vehiclesApi.list)
  const [placed, setPlaced] = useState<{ order: Order; quote: Quote } | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  if (zones.loading || vehicles.loading) {
    return <p>Učitavanje…</p>
  }
  const loadError = zones.error ?? vehicles.error
  if (loadError !== null) {
    return <p className="error" role="alert">{errorMessage(loadError)}</p>
  }

  const zone = zones.data?.find((candidate) => candidate.id === zoneId)
  if (zone === undefined) {
    return (
      <>
        <h1>Novo parkiranje</h1>
        <p>Zona nije pronađena ili trenutno nije aktivna.</p>
        <p><Link to="/zones">Nazad na zone</Link></p>
      </>
    )
  }

  return (
    <>
      <h1>Novo parkiranje</h1>
      <p>{`${zone.name} (${zone.code}), ${zone.location}`}</p>
      {vehicles.data?.length === 0 && (
        <p>
          Nemate unetih vozila. <Link to="/vehicles">Dodajte vozilo</Link>
        </p>
      )}
      {vehicles.data && vehicles.data.length > 0 && (placed === null ? (
        <ParkingChoice
          zone={zone}
          vehicles={vehicles.data}
          notice={notice}
          onOrdered={(order, quote) => {
            setNotice(null)
            setPlaced({ order, quote })
          }}
        />
      ) : (
        <OrderSummary
          order={placed.order}
          quote={placed.quote}
          onUnpayable={(message) => {
            setNotice(message)
            setPlaced(null)
          }}
        />
      ))}
    </>
  )
}
