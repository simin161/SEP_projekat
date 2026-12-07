import { screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { jsonResponse, mockRoutes, problem, requestsTo } from '../test/fetchMock'
import { currentLocation } from '../test/renderApp'
import { renderSignedIn, signInRoutes } from '../test/signedIn'

const parking = {
  id: 'm1',
  merchantId: 'MER-ABCDEFGH2345',
  name: 'Parking',
  status: 'ACTIVE',
  webhookUrl: 'http://localhost:8081/api/webhooks/psp',
  successUrl: 'http://localhost:5173/s',
  failedUrl: 'http://localhost:5173/f',
  errorUrl: 'http://localhost:5173/e',
  rateLimitPerMin: 600,
  createdAt: '2026-12-07T10:00:00Z',
}

const card = { code: 'CARD', name: 'Payment card', currencies: ['RSD', 'EUR'], active: false, providerMerchantId: null }
const qr = { code: 'IPS_QR', name: 'IPS QR', currencies: ['RSD'], active: false, providerMerchantId: null }

describe('merchants page', () => {
  it('shows the new merchant secrets once and forgets them after confirmation', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': [() => jsonResponse(200, []), () => jsonResponse(200, [parking])],
      'POST /api/admin/merchants': () => jsonResponse(201, {
        merchant: parking,
        apiSecret: 'test-api-secret',
        adminEmail: 'shop@example.com',
        temporaryPassword: 'TestTempPass1234',
      }),
    })
    const user = await renderSignedIn('/admin/merchants')

    await user.click(await screen.findByRole('button', { name: 'Novi trgovac' }))
    await user.type(screen.getByLabelText('Naziv'), 'Parking')
    await user.type(screen.getByLabelText('E-mail administratora'), 'shop@example.com')
    await user.type(screen.getByLabelText('Webhook URL'), parking.webhookUrl)
    await user.type(screen.getByLabelText('URL za uspešno plaćanje'), parking.successUrl)
    await user.type(screen.getByLabelText('URL za neuspešno plaćanje'), parking.failedUrl)
    await user.type(screen.getByLabelText('URL za grešku'), parking.errorUrl)
    await user.click(screen.getByRole('button', { name: 'Kreiraj trgovca' }))

    const secrets = await screen.findByRole('alertdialog')
    expect(within(secrets).getByText('test-api-secret')).toBeInTheDocument()
    expect(within(secrets).getByText('TestTempPass1234')).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'POST /api/admin/merchants')[0].body).toEqual({
      name: 'Parking',
      adminEmail: 'shop@example.com',
      webhookUrl: parking.webhookUrl,
      successUrl: parking.successUrl,
      failedUrl: parking.failedUrl,
      errorUrl: parking.errorUrl,
    })
    expect(await screen.findByRole('link', { name: 'Parking' })).toBeInTheDocument()

    await user.click(within(secrets).getByRole('button', { name: 'Sačuvao/la sam podatke' }))

    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    expect(screen.queryByText('test-api-secret')).not.toBeInTheDocument()
    expect(document.body.textContent).not.toContain('TestTempPass1234')
  })

  it('explains that the admin email is taken', async () => {
    mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, [parking]),
      'POST /api/admin/merchants': () => problem(409, { code: 'user.emailTaken' }),
    })
    const user = await renderSignedIn('/admin/merchants')

    await user.click(await screen.findByRole('button', { name: 'Novi trgovac' }))
    await user.type(screen.getByLabelText('Naziv'), 'Parking 2')
    await user.type(screen.getByLabelText('E-mail administratora'), 'shop@example.com')
    for (const label of ['Webhook URL', 'URL za uspešno plaćanje', 'URL za neuspešno plaćanje', 'URL za grešku']) {
      await user.type(screen.getByLabelText(label), 'http://localhost:5173/x')
    }
    await user.click(screen.getByRole('button', { name: 'Kreiraj trgovca' }))

    expect(await screen.findByText('Korisnik sa ovim e-mailom već postoji.')).toBeInTheDocument()
    expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
  })
})

describe('merchant detail page', () => {
  function detailRoutes(extra: Parameters<typeof mockRoutes>[0] = {}) {
    return mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, [parking]),
      'GET /api/admin/merchants/m1': () => jsonResponse(200, parking),
      'GET /api/admin/merchants/m1/methods': () => jsonResponse(200, [card, qr]),
      ...extra,
    })
  }

  async function openDetail() {
    const user = await renderSignedIn('/admin/merchants')
    await user.click(await screen.findByRole('link', { name: 'Parking' }))
    await waitFor(() => expect(currentLocation()).toBe('/admin/merchants/m1'))
    await screen.findByLabelText('MERCHANT_ID za Payment card')
    return user
  }

  it('saves the bank merchant id and reports it on that row only', async () => {
    const fetchMock = detailRoutes({
      'PUT /api/admin/merchants/m1/methods/CARD/provider': () =>
        jsonResponse(200, { ...card, providerMerchantId: 'PARKING-001' }),
    })
    const user = await openDetail()

    await user.type(screen.getByLabelText('MERCHANT_ID za Payment card'), ' PARKING-001 ')
    const cardRow = screen.getByLabelText('MERCHANT_ID za Payment card').closest('tr') as HTMLElement
    await user.click(within(cardRow).getByRole('button', { name: 'Sačuvaj' }))

    expect(await within(cardRow).findByText('Sačuvano.')).toBeInTheDocument()
    const qrRow = screen.getByLabelText('MERCHANT_ID za IPS QR').closest('tr') as HTMLElement
    expect(within(qrRow).queryByText('Sačuvano.')).not.toBeInTheDocument()
    expect(requestsTo(fetchMock, 'PUT /api/admin/merchants/m1/methods/CARD/provider')[0].body)
      .toEqual({ providerMerchantId: 'PARKING-001' })
  })

  it('asks before suspending and sends nothing when cancelled', async () => {
    const fetchMock = detailRoutes({
      'PATCH /api/admin/merchants/m1/status': () => jsonResponse(200, { ...parking, status: 'SUSPENDED' }),
    })
    const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
    const user = await openDetail()

    await user.click(screen.getByRole('button', { name: 'Suspenduj' }))
    expect(requestsTo(fetchMock, 'PATCH /api/admin/merchants/m1/status')).toHaveLength(0)

    await user.click(screen.getByRole('button', { name: 'Suspenduj' }))

    expect(await screen.findByRole('button', { name: 'Aktiviraj' })).toBeInTheDocument()
    expect(screen.getByText('Suspendovan')).toBeInTheDocument()
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(requestsTo(fetchMock, 'PATCH /api/admin/merchants/m1/status')[0].body).toEqual({ status: 'SUSPENDED' })
  })
})

describe('payment methods page', () => {
  it('lists every method with its plug-in', async () => {
    mockRoutes({
      ...signInRoutes('SUPER_ADMIN'),
      'GET /api/admin/merchants': () => jsonResponse(200, []),
      'GET /api/admin/payment-methods': () => jsonResponse(200, [
        { id: 'p1', code: 'CARD', name: 'Payment card', currencies: ['RSD'], active: true, pluginCode: 'card-qr', pluginStatus: 'ACTIVE' },
        { id: 'p2', code: 'PAYPAL', name: 'PayPal', currencies: ['EUR'], active: true, pluginCode: 'paypal', pluginStatus: 'DISABLED' },
      ]),
    })
    const user = await renderSignedIn('/admin/merchants')

    await user.click(screen.getByRole('link', { name: 'Metode plaćanja' }))

    expect(await screen.findByText('card-qr')).toBeInTheDocument()
    expect(screen.getByText('Isključen')).toBeInTheDocument()
  })
})
