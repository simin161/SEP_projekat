import { act, screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { tokenStore } from '../auth/tokenStore'
import { jsonResponse, mockRoutes, type RouteReply } from '../test/fetchMock'
import { session } from '../test/historyFixtures'
import { renderApp } from '../test/renderApp'
import { G1 } from '../test/zoneFixtures'
import type { Session } from './types'

const ACTIVE = 'GET /api/sessions/active'

const sessions = (...list: Session[]): RouteReply => () => jsonResponse(200, list)

/** Lets pending requests finish and the given time pass. */
async function wait(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms))
}

async function openPage() {
  renderApp('/sessions')
  await wait(0)
}

function row(plate: string) {
  return within(screen.getByRole('cell', { name: plate }).closest('tr') as HTMLElement)
}

describe('ActiveSessionsPage', () => {
  beforeEach(() => {
    tokenStore.set('tok', 1800)
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('lists sessions with zone, vehicle, end and remaining time', async () => {
    mockRoutes({ [ACTIVE]: sessions(session({ remainingSeconds: 1200, endAt: '2026-11-24T19:50:00Z' })) })
    await openPage()

    expect(screen.getByRole('heading', { name: 'Aktivne sesije' })).toBeInTheDocument()
    const cells = row('NS123AB')
    expect(cells.getByText(G1.name)).toBeInTheDocument()
    expect(cells.getByText('24.11.2026. 20:50')).toBeInTheDocument()
    expect(cells.getByText('20 min 00 s')).toBeInTheDocument()
  })

  it('counts the remaining time down every second', async () => {
    mockRoutes({ [ACTIVE]: sessions(session({ remainingSeconds: 1200 })) })
    await openPage()

    await wait(1000)

    expect(row('NS123AB').getByText('19 min 59 s')).toBeInTheDocument()
  })

  it('highlights a session that ends in under 5 minutes', async () => {
    mockRoutes({
      [ACTIVE]: sessions(
        session({ id: 's1', plateNumber: 'NS123AB', remainingSeconds: 240 }),
        session({ id: 's2', plateNumber: 'BG456CD', remainingSeconds: 1200 }),
      ),
    })
    await openPage()

    expect(row('NS123AB').getByText('Ističe uskoro')).toBeInTheDocument()
    expect(row('BG456CD').queryByText('Ističe uskoro')).not.toBeInTheDocument()
  })

  it('reloads from the server when a countdown ends', async () => {
    const fetchMock = mockRoutes({ [ACTIVE]: [sessions(session({ remainingSeconds: 1 })), sessions()] })
    await openPage()
    expect(fetchMock).toHaveBeenCalledTimes(1)

    await wait(1000)

    expect(fetchMock).toHaveBeenCalledTimes(2)
    expect(screen.getByText('Nemate aktivnih parkiranja.')).toBeInTheDocument()
  })

  it('reloads from the server every 60 s', async () => {
    const fetchMock = mockRoutes({ [ACTIVE]: sessions(session({ remainingSeconds: 3600 })) })
    await openPage()

    await wait(59_000)
    expect(fetchMock).toHaveBeenCalledTimes(1)

    await wait(1000)
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('keeps the list on screen while it reloads', async () => {
    mockRoutes({
      [ACTIVE]: [
        sessions(session({ remainingSeconds: 3600 })),
        () => new Promise<Response>(() => {}),
      ],
    })
    await openPage()

    await wait(60_000)

    expect(screen.getByRole('cell', { name: 'NS123AB' })).toBeInTheDocument()
    expect(screen.queryByText('Učitavanje…')).not.toBeInTheDocument()
  })

  it('says so when there are no active sessions', async () => {
    mockRoutes({ [ACTIVE]: sessions() })
    await openPage()

    expect(screen.getByText('Nemate aktivnih parkiranja.')).toBeInTheDocument()
  })

  it('shows an error when the server cannot be reached', async () => {
    mockRoutes({ [ACTIVE]: () => new TypeError('Failed to fetch') })
    await openPage()

    expect(screen.getByRole('alert')).toHaveTextContent('Server nije dostupan, pokušajte ponovo.')
  })
})
