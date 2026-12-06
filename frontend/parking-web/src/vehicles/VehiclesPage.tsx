import { useCallback, useState } from 'react'
import { ApiError } from '../api/ApiError'
import { errorMessage } from '../api/errorMessage'
import { useLoad } from '../common/useLoad'
import { AddVehicleForm } from './AddVehicleForm'
import type { Vehicle } from './types'
import { vehiclesApi } from './vehiclesApi'

/** Message of the last add or delete, shown where that action happened. A new action replaces it. */
interface ActionError {
  place: 'list' | 'form'
  text: string
}

export function VehiclesPage() {
  const { data: vehicles, error, loading, reload } = useLoad(vehiclesApi.list)
  const [actionError, setActionError] = useState<ActionError | null>(null)
  const [deletingId, setDeletingId] = useState<string | null>(null)

  const setFormError = useCallback(
    (text: string | null) => setActionError(text === null ? null : { place: 'form', text }),
    [],
  )

  async function handleDelete(vehicle: Vehicle) {
    if (!window.confirm(`Obrisati vozilo ${vehicle.plateNumber}?`)) {
      return
    }
    setActionError(null)
    setDeletingId(vehicle.id)
    try {
      await vehiclesApi.remove(vehicle.id)
      reload()
    } catch (e) {
      const text = errorMessage(e, {
        404: 'Vozilo nije pronađeno.',
        409: 'Vozilo ima istoriju parkiranja i ne može se obrisati.',
      })
      setActionError({ place: 'list', text })
      if (e instanceof ApiError && e.status === 404) {
        reload()
      }
    } finally {
      setDeletingId(null)
    }
  }

  return (
    <>
      <h1>Vozila</h1>
      {loading && vehicles === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {actionError?.place === 'list' && <p className="error" role="alert">{actionError.text}</p>}
      {vehicles?.length === 0 && <p>Nemate unetih vozila.</p>}
      {vehicles !== null && vehicles.length > 0 && (
        <table>
          <thead>
            <tr>
              <th scope="col">Registarska oznaka</th>
              <th scope="col">Naziv</th>
              <th scope="col"><span className="visually-hidden">Akcije</span></th>
            </tr>
          </thead>
          <tbody>
            {vehicles.map((vehicle) => (
              <tr key={vehicle.id}>
                <td>{vehicle.plateNumber}</td>
                <td>{vehicle.label}</td>
                <td>
                  <button
                    type="button"
                    className="secondary"
                    aria-label={`Obriši ${vehicle.plateNumber}`}
                    disabled={deletingId === vehicle.id}
                    onClick={() => handleDelete(vehicle)}
                  >
                    Obriši
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <h2>Novo vozilo</h2>
      <AddVehicleForm
        error={actionError?.place === 'form' ? actionError.text : null}
        onError={setFormError}
        onAdded={reload}
      />
    </>
  )
}
