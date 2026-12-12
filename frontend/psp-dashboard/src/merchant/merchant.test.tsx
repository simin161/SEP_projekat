import { screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { jsonResponse, mockRoutes, problem, requestsTo } from '../test/fetchMock'
import { renderSignedIn, signInRoutes } from '../test/signedIn'

const card = { code: 'CARD', name: 'Payment card', currencies: ['RSD'], active: true, providerMerchantId: 'PARKING-001' }
const qr = { code: 'IPS_QR', name: 'IPS QR', currencies: ['RSD'], active: false, providerMerchantId: 'PARKING-001' }
const paypal = { code: 'PAYPAL', name: 'PayPal', currencies: ['EUR'], active: false, providerMerchantId: null }

const profile = {
  id: 'm1',
  merchantId: 'MER-ABCDEFGH2345',
  name: 'Parking',
  status: 'ACTIVE',
  webhookUrl: 'http://localhost:8081/api/psp/webhooks',
  successUrl: 'http://localhost:5173/s',
  failedUrl: 'http://localhost:5173/f',
  errorUrl: 'http://localhost:5173/e',
  rateLimitPerMin: 600,
  createdAt: '2026-12-07T10:00:00Z',
}

const rowOf = (name: string) => screen.getByLabelText(name).closest('tr') as HTMLElement

describe('merchant methods page', () => {
  it('keeps the last active method on and explains why, on that row', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => jsonResponse(200, [card, qr, paypal]),
      'PUT /api/merchant/methods/CARD': () => problem(409, { code: 'method.lastActive' }),
    })
    const user = await renderSignedIn('/merchant/methods')

    await user.click(await screen.findByRole('switch', { name: 'Payment card' }))

    expect(await within(rowOf('Payment card')).findByText('Bar jedna metoda plaćanja mora ostati uključena.'))
      .toBeInTheDocument()
    expect(screen.getByRole('switch', { name: 'Payment card' })).toBeChecked()
    expect(within(rowOf('IPS QR')).queryByRole('alert')).not.toBeInTheDocument()
    expect(requestsTo(fetchMock, 'PUT /api/merchant/methods/CARD')[0].body).toEqual({ active: false })
  })

  it('switches a configured method on once the server agrees', async () => {
    mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => jsonResponse(200, [card, qr, paypal]),
      'PUT /api/merchant/methods/IPS_QR': () => jsonResponse(200, { ...qr, active: true }),
    })
    const user = await renderSignedIn('/merchant/methods')

    await user.click(await screen.findByRole('switch', { name: 'IPS QR' }))

    expect(await within(rowOf('IPS QR')).findByText('Uključena')).toBeInTheDocument()
    expect(screen.getByRole('switch', { name: 'IPS QR' })).toBeChecked()
  })

  it('locks a method the PSP has not configured yet', async () => {
    mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => jsonResponse(200, [card, qr, paypal]),
    })
    await renderSignedIn('/merchant/methods')

    expect(await screen.findByRole('switch', { name: 'PayPal' })).toBeDisabled()
    expect(within(rowOf('PayPal')).getByText('Čeka podešavanje od strane PSP-a')).toBeInTheDocument()
  })

  it('tells a suspended merchant why nothing loads', async () => {
    mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => problem(403, { code: 'merchant.suspended' }),
    })
    await renderSignedIn('/merchant/methods')

    expect(await screen.findByText(/Vaš nalog trgovca je suspendovan/)).toBeInTheDocument()
  })
})

describe('merchant settings page', () => {
  it('starts from the saved URLs and sends the edited ones', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => jsonResponse(200, [card]),
      'GET /api/merchant/profile': () => jsonResponse(200, profile),
      'PUT /api/merchant/settings': () => jsonResponse(200, { ...profile, errorUrl: 'http://localhost:5173/greska' }),
    })
    const user = await renderSignedIn('/merchant/methods')
    await user.click(screen.getByRole('link', { name: 'Podešavanja' }))

    const errorUrl = await screen.findByLabelText('URL za grešku')
    expect(errorUrl).toHaveValue('http://localhost:5173/e')
    await user.clear(errorUrl)
    await user.type(errorUrl, 'http://localhost:5173/greska')
    await user.click(screen.getByRole('button', { name: 'Sačuvaj' }))

    expect(await screen.findByText('Podešavanja su sačuvana.')).toBeInTheDocument()
    expect(requestsTo(fetchMock, 'PUT /api/merchant/settings')[0].body).toEqual({
      webhookUrl: profile.webhookUrl,
      successUrl: profile.successUrl,
      failedUrl: profile.failedUrl,
      errorUrl: 'http://localhost:5173/greska',
    })
  })
})

describe('API key page', () => {
  it('rotates only after confirmation and shows the new secret once', async () => {
    const fetchMock = mockRoutes({
      ...signInRoutes('MERCHANT_ADMIN'),
      'GET /api/merchant/methods': () => jsonResponse(200, [card]),
      'POST /api/merchant/api-key/rotate': () =>
        jsonResponse(200, { merchantId: 'MER-ABCDEFGH2345', apiSecret: 'test-new-secret' }),
    })
    vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
    const user = await renderSignedIn('/merchant/methods')
    await user.click(screen.getByRole('link', { name: 'API ključ' }))

    await user.click(await screen.findByRole('button', { name: 'Generiši novi API ključ' }))
    expect(requestsTo(fetchMock, 'POST /api/merchant/api-key/rotate')).toHaveLength(0)

    await user.click(screen.getByRole('button', { name: 'Generiši novi API ključ' }))
    expect(await screen.findByText('test-new-secret')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Sačuvao/la sam podatke' }))
    expect(screen.queryByText('test-new-secret')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Generiši novi API ključ' })).toBeInTheDocument()
  })
})
