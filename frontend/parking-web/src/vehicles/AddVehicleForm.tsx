import { useState, type FormEvent } from 'react'
import { errorMessage } from '../api/errorMessage'
import { isValidPlate, normalizePlate, PLATE_RULE_MESSAGE } from './plateNumber'
import { vehiclesApi } from './vehiclesApi'

interface AddVehicleFormProps {
  /** Owned by the page, so another action on the page can clear it. */
  error: string | null
  onError: (text: string | null) => void
  onAdded: () => void
}

export function AddVehicleForm({ error, onError, onAdded }: AddVehicleFormProps) {
  const [plate, setPlate] = useState('')
  const [label, setLabel] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const plateNumber = normalizePlate(plate)
    if (!isValidPlate(plateNumber)) {
      onError(PLATE_RULE_MESSAGE)
      return
    }
    onError(null)
    setSubmitting(true)
    try {
      await vehiclesApi.add(plateNumber, label.trim() || undefined)
      setPlate('')
      setLabel('')
      onAdded()
    } catch (e) {
      onError(errorMessage(e, {
        400: 'Proverite unete podatke.',
        409: 'Vozilo sa ovom oznakom je već uneto.',
      }))
    } finally {
      setSubmitting(false)
    }
  }

  function edit(setValue: (value: string) => void, value: string) {
    setValue(value)
    if (error !== null) {
      onError(null)
    }
  }

  return (
    <form className="form" onSubmit={handleSubmit}>
      <div className="field">
        <label htmlFor="vehicle-plate">Registarska oznaka</label>
        <input
          id="vehicle-plate"
          required
          aria-describedby="vehicle-plate-hint"
          value={plate}
          onChange={(e) => edit(setPlate, e.target.value)}
        />
        <span id="vehicle-plate-hint" className="hint">Npr. NS 123-AB</span>
      </div>
      <div className="field">
        <label htmlFor="vehicle-label">Naziv (opciono)</label>
        <input id="vehicle-label" maxLength={50} value={label} onChange={(e) => edit(setLabel, e.target.value)} />
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <div>
        <button type="submit" disabled={submitting}>Dodaj vozilo</button>
      </div>
    </form>
  )
}
