import { screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { jsonResponse, mockRoutes, problem, requestsTo } from '../test/fetchMock'
import { renderSignedIn, signInRoutes } from '../test/signedIn'

const cardQr = {
  id: 'p1', code: 'card-qr', baseUrl: 'http://localhost:8083', certFingerprint: null, version: '0.1.0',
  status: 'ACTIVE', registeredAt: '2026-12-01T10:00:00Z', methods: ['CARD', 'IPS_QR'],
}
const payoneer = {
  id: 'p9', code: 'payoneer', baseUrl: 'http://localhost:8099', certFingerprint: null, version: '1.0.0',
  status: 'ACTIVE', registeredAt: '2026-12-07T10:00:00Z', methods: ['PAYONEER'],
}
const registry = { instanceId: 'core1', loadedAt: '2026-12-07T10:00:00Z', plugins: [{ code: 'card-qr', status: 'ACTIVE', methods: ['CARD'] }] }

const pluginRoutes = (extra: Parameters<typeof mockRoutes>[0] = {}) => mockRoutes({
  ...signInRoutes('SUPER_ADMIN'),
  'GET /api/admin/merchants': () => jsonResponse(200, []),
  'GET /api/admin/plugins/registry': () => jsonResponse(200, registry),
  ...extra,
})

async function openPlugins() {
  const user = await renderSignedIn('/admin/merchants')
  await user.click(screen.getByRole('link', { name: 'Plug-inovi' }))
  await screen.findByRole('button', { name: 'Isključi card-qr' })
  return user
}

describe('plug-ins page', () => {
  it('registers a plug-in and reloads the list', async () => {
    const fetchMock = pluginRoutes({
      'GET /api/admin/plugins': [() => jsonResponse(200, [cardQr]), () => jsonResponse(200, [cardQr, payoneer])],
      'POST /api/admin/plugins': () => jsonResponse(201, payoneer),
    })
    const user = await openPlugins()

    await user.click(screen.getByRole('button', { name: 'Novi plug-in' }))
    await user.type(screen.getByLabelText('Šifra'), 'payoneer')
    await user.type(screen.getByLabelText('Adresa plug-ina'), 'http://localhost:8099')
    await user.click(screen.getByRole('button', { name: 'Registruj plug-in' }))

    expect(await screen.findByText('Plug-in „payoneer” je registrovan (PAYONEER).')).toBeInTheDocument()
    expect(await screen.findByText('PAYONEER')).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'POST /api/admin/plugins')[0].body)
      .toEqual({ code: 'payoneer', baseUrl: 'http://localhost:8099' })
  })

  it('says nothing was saved when the plug-in does not answer', async () => {
    pluginRoutes({
      'GET /api/admin/plugins': () => jsonResponse(200, [cardQr]),
      'POST /api/admin/plugins': () => problem(422, { code: 'plugin.unreachable' }),
    })
    const user = await openPlugins()

    await user.click(screen.getByRole('button', { name: 'Novi plug-in' }))
    await user.type(screen.getByLabelText('Šifra'), 'payoneer')
    await user.type(screen.getByLabelText('Adresa plug-ina'), 'http://localhost:8099')
    await user.click(screen.getByRole('button', { name: 'Registruj plug-in' }))

    expect(await screen.findByText(/Plug-in se nije javio na \/capabilities. Ništa nije sačuvano/)).toBeInTheDocument()
  })

  it('disables a plug-in only after confirmation', async () => {
    const fetchMock = pluginRoutes({
      'GET /api/admin/plugins': [() => jsonResponse(200, [cardQr]), () => jsonResponse(200, [{ ...cardQr, status: 'DISABLED' }])],
      'PUT /api/admin/plugins/p1': () => jsonResponse(200, { ...cardQr, status: 'DISABLED' }),
    })
    vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
    const user = await openPlugins()

    await user.click(screen.getByRole('button', { name: 'Isključi card-qr' }))
    expect(requestsTo(fetchMock, 'PUT /api/admin/plugins/p1')).toHaveLength(0)

    await user.click(screen.getByRole('button', { name: 'Isključi card-qr' }))

    expect(await screen.findByRole('button', { name: 'Uključi card-qr' })).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'PUT /api/admin/plugins/p1')[0].body).toEqual({ status: 'DISABLED' })
    expect(screen.getByText('core1')).toBeInTheDocument()
  })
})

const entry = (id: number, extra: Record<string, unknown> = {}) => ({
  id,
  createdAt: '2026-12-07T10:00:00Z',
  actorUserId: 'u7',
  actorEmail: 'shop@example.com',
  actorType: 'USER',
  action: 'LOGIN_FAILED',
  entityType: 'psp_user',
  entityId: 'u7',
  result: 'FAILURE',
  sourceIp: '10.0.0.1',
  details: { reason: 'BAD_PASSWORD' },
  ...extra,
})

const page = (content: unknown[], number: number, totalElements: number) =>
  jsonResponse(200, { content, page: number, size: 20, totalElements, totalPages: Math.ceil(totalElements / 20) })

async function openAudit() {
  const user = await renderSignedIn('/admin/merchants')
  await user.click(screen.getByRole('link', { name: 'Audit log' }))
  return user
}

describe('audit log page', () => {
  it('pages through the log newest first', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, []),
      'GET /api/admin/audit-logs?page=0&size=20': () => page([entry(30)], 0, 25),
      'GET /api/admin/audit-logs?page=1&size=20': () => page([entry(5, { action: 'MERCHANT_CREATED', result: 'SUCCESS' })], 1, 25),
    })
    const user = await openAudit()

    expect(await screen.findByText('Strana 1 od 2 · 25 zapisa')).toBeInTheDocument()
    expect(screen.getByText('{"reason":"BAD_PASSWORD"}')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Sledeća' }))

    expect(await screen.findByText('MERCHANT_CREATED')).toBeInTheDocument()
    expect(screen.getByText('Strana 2 od 2 · 25 zapisa')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sledeća' })).toBeDisabled()
    expect(requestsTo(fetchMock, 'GET /api/admin/audit-logs?page=1&size=20')).toHaveLength(1)
  })

  it('sends the filters and narrows to one user by clicking their email', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, []),
      'GET /api/admin/audit-logs?page=0&size=20': () => page([entry(30)], 0, 1),
      'GET /api/admin/audit-logs?page=0&size=20&action=LOGIN_FAILED&result=FAILURE': () => page([entry(30)], 0, 1),
      'GET /api/admin/audit-logs?page=0&size=20&actor=u7&action=LOGIN_FAILED&result=FAILURE': () => page([entry(30)], 0, 1),
    })
    const user = await openAudit()
    await screen.findByText('Strana 1 od 1 · 1 zapisa')

    await user.type(screen.getByLabelText('Akcija'), 'login_failed')
    await user.selectOptions(screen.getByLabelText('Rezultat'), 'FAILURE')
    await user.click(screen.getByRole('button', { name: 'Primeni' }))
    await user.click(await within(screen.getByRole('table')).findByRole('button', { name: 'shop@example.com' }))

    expect(await screen.findByText(/Samo radnje korisnika/)).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'GET /api/admin/audit-logs?page=0&size=20&actor=u7&action=LOGIN_FAILED&result=FAILURE'))
      .not.toHaveLength(0)
  })

  it('explains an inverted date range', async () => {
    mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, []),
      'GET /api/admin/audit-logs?page=0&size=20': () => page([], 0, 0),
      [`GET /api/admin/audit-logs?page=0&size=20&from=${encodeURIComponent(new Date('2026-12-07T10:00').toISOString())}&to=${encodeURIComponent(new Date('2026-12-01T10:00').toISOString())}`]:
        () => problem(422, { code: 'auditLog.invalidRange' }),
    })
    const user = await openAudit()
    await screen.findByText('Nema zapisa za izabrane filtere.')

    await user.type(screen.getByLabelText('Od'), '2026-12-07T10:00')
    await user.type(screen.getByLabelText('Do'), '2026-12-01T10:00')
    await user.click(screen.getByRole('button', { name: 'Primeni' }))

    expect(await screen.findByText('„Od” mora biti pre „Do”.')).toBeInTheDocument()
  })
})
