import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockFetch, problem, requestOf } from '../test/fetchMock'
import { currentLocation, renderApp } from '../test/renderApp'

const car = { id: 'v1', plateNumber: 'NS123AB', label: 'Porodični auto' }
const van = { id: 'v2', plateNumber: 'BG456CD', label: null }

async function addVehicle(plate: string, label = '') {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Registarska oznaka'), plate)
  if (label) {
    await user.type(screen.getByLabelText('Naziv (opciono)'), label)
  }
  await user.click(screen.getByRole('button', { name: 'Dodaj vozilo' }))
}

describe('VehiclesPage', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
  })

  it('lists vehicles', async () => {
    const fetchMock = mockFetch(jsonResponse(200, [van, car]))
    renderApp('/vehicles')

    const table = await screen.findByRole('table')
    expect(within(table).getByText('NS123AB')).toBeInTheDocument()
    expect(within(table).getByText('Porodični auto')).toBeInTheDocument()
    expect(within(table).getByText('BG456CD')).toBeInTheDocument()
    expect(requestOf(fetchMock, 0)).toMatchObject({ url: '/api/vehicles', method: 'GET' })
    expect(requestOf(fetchMock, 0).headers.get('Authorization')).toBe('Bearer tok')
  })

  it('says when there are no vehicles', async () => {
    mockFetch(jsonResponse(200, []))
    renderApp('/vehicles')

    expect(await screen.findByText('Nemate unetih vozila.')).toBeInTheDocument()
  })

  it('adds vehicle and reloads list', async () => {
    const fetchMock = mockFetch(
      jsonResponse(200, []),
      jsonResponse(201, car),
      jsonResponse(200, [car]),
    )
    renderApp('/vehicles')
    await screen.findByText('Nemate unetih vozila.')

    await addVehicle('ns 123-ab', 'Porodični auto')

    expect(await screen.findByRole('cell', { name: 'NS123AB' })).toBeInTheDocument()
    expect(requestOf(fetchMock, 1)).toMatchObject({
      url: '/api/vehicles',
      method: 'POST',
      body: { plateNumber: 'NS123AB', label: 'Porodični auto' },
    })
    expect(requestOf(fetchMock, 2)).toMatchObject({ url: '/api/vehicles', method: 'GET' })
    expect(screen.getByLabelText('Registarska oznaka')).toHaveValue('')
  })

  it('sends no label when it is empty', async () => {
    const fetchMock = mockFetch(jsonResponse(200, []), jsonResponse(201, van), jsonResponse(200, [van]))
    renderApp('/vehicles')
    await screen.findByText('Nemate unetih vozila.')

    await addVehicle('BG456CD')

    await screen.findByRole('cell', { name: 'BG456CD' })
    expect(requestOf(fetchMock, 1).body).toEqual({ plateNumber: 'BG456CD' })
  })

  it('rejects an invalid plate before sending', async () => {
    const fetchMock = mockFetch(jsonResponse(200, []))
    renderApp('/vehicles')
    await screen.findByText('Nemate unetih vozila.')

    await addVehicle('N-')

    expect(await screen.findByText('Registarska oznaka mora imati od 2 do 12 slova ili cifara.')).toBeInTheDocument()
    expect(fetchMock).toHaveBeenCalledOnce()
  })

  it('shows conflict message', async () => {
    mockFetch(jsonResponse(200, [car]), problem(409, { detail: 'Vehicle already registered' }))
    renderApp('/vehicles')
    await screen.findByRole('table')

    await addVehicle('NS123AB')

    expect(await screen.findByText('Vozilo sa ovom oznakom je već uneto.')).toBeInTheDocument()
  })

  it('deletes after confirmation and reloads list', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    const fetchMock = mockFetch(jsonResponse(200, [car]), jsonResponse(204), jsonResponse(200, []))
    renderApp('/vehicles')
    await screen.findByRole('table')

    await userEvent.setup().click(screen.getByRole('button', { name: 'Obriši NS123AB' }))

    expect(await screen.findByText('Nemate unetih vozila.')).toBeInTheDocument()
    expect(confirm).toHaveBeenCalledWith('Obrisati vozilo NS123AB?')
    expect(requestOf(fetchMock, 1)).toMatchObject({ url: '/api/vehicles/v1', method: 'DELETE' })
  })

  it('does not delete without confirmation', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false)
    const fetchMock = mockFetch(jsonResponse(200, [car]))
    renderApp('/vehicles')
    await screen.findByRole('table')

    await userEvent.setup().click(screen.getByRole('button', { name: 'Obriši NS123AB' }))

    expect(fetchMock).toHaveBeenCalledOnce()
    expect(screen.getByRole('cell', { name: 'NS123AB' })).toBeInTheDocument()
  })

  it('explains that a vehicle with parking history cannot be deleted', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    mockFetch(jsonResponse(200, [car]), problem(409, { detail: 'Vehicle has parking history' }))
    renderApp('/vehicles')
    await screen.findByRole('table')

    await userEvent.setup().click(screen.getByRole('button', { name: 'Obriši NS123AB' }))

    expect(await screen.findByText('Vozilo ima istoriju parkiranja i ne može se obrisati.')).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'NS123AB' })).toBeInTheDocument()
  })

  it('sends the user to login when the token is rejected', async () => {
    mockFetch(problem(401))
    renderApp('/vehicles')

    await waitFor(() => expect(currentLocation()).toBe('/login?next=%2Fvehicles'))
    expect(tokenStore.get()).toBeNull()
  })

  describe('stale messages', () => {
    const conflictText = 'Vozilo sa ovom oznakom je već uneto.'
    const historyText = 'Vozilo ima istoriju parkiranja i ne može se obrisati.'

    it('clears the add error after a delete', async () => {
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      mockFetch(jsonResponse(200, [car]), problem(409), jsonResponse(204), jsonResponse(200, []))
      renderApp('/vehicles')
      await screen.findByRole('table')
      await addVehicle('NS123AB')
      await screen.findByText(conflictText)

      await userEvent.setup().click(screen.getByRole('button', { name: 'Obriši NS123AB' }))

      await screen.findByText('Nemate unetih vozila.')
      expect(screen.queryByText(conflictText)).not.toBeInTheDocument()
    })

    it('clears the delete error when adding', async () => {
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      mockFetch(jsonResponse(200, [car]), problem(409), jsonResponse(201, van), jsonResponse(200, [van, car]))
      renderApp('/vehicles')
      await screen.findByRole('table')
      await userEvent.setup().click(screen.getByRole('button', { name: 'Obriši NS123AB' }))
      await screen.findByText(historyText)

      await addVehicle('BG456CD')

      await screen.findByRole('cell', { name: 'BG456CD' })
      expect(screen.queryByText(historyText)).not.toBeInTheDocument()
    })

    it('clears the add error when the plate is edited', async () => {
      mockFetch(jsonResponse(200, [car]), problem(409))
      renderApp('/vehicles')
      await screen.findByRole('table')
      await addVehicle('NS123AB')
      await screen.findByText(conflictText)

      await userEvent.setup().type(screen.getByLabelText('Registarska oznaka'), 'C')

      expect(screen.queryByText(conflictText)).not.toBeInTheDocument()
    })
  })
})
