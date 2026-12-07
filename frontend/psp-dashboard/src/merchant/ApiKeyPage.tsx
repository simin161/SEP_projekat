import { useState } from 'react'
import { errorMessage } from '../api/errorMessage'
import { OneTimeSecrets } from '../common/OneTimeSecrets'
import { MERCHANT_ERRORS, merchantApi, type ApiKeyResponse } from './merchantApi'

export function ApiKeyPage() {
  const [issued, setIssued] = useState<ApiKeyResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [rotating, setRotating] = useState(false)

  async function rotate() {
    const question = 'Generisati novi API ključ? Stari ključ odmah prestaje da važi i vaš sistem mora početi da koristi novi.'
    if (!window.confirm(question)) {
      return
    }
    setError(null)
    setRotating(true)
    try {
      setIssued(await merchantApi.rotateApiKey())
    } catch (e) {
      setError(errorMessage(e, {}, MERCHANT_ERRORS))
    } finally {
      setRotating(false)
    }
  }

  return (
    <>
      <h1>API ključ</h1>
      <p>
        Vaš sistem (npr. parking) potpisuje svaki zahtev ka PSP-u ovim tajnim ključem (HMAC). PSP čuva samo njegovu
        šifrovanu vrednost i ne može ga ponovo prikazati. Ako je ključ izgubljen ili otkriven, generišite novi.
      </p>
      {issued !== null ? (
        <OneTimeSecrets
          title="Novi API ključ je generisan"
          warning="Ključ se prikazuje samo sada. Sačuvajte ga i podesite u svom sistemu — kasnije ga nećete moći ponovo videti."
          items={[
            { label: 'Merchant ID', value: issued.merchantId },
            { label: 'API secret', value: issued.apiSecret },
          ]}
          onDone={() => setIssued(null)}
        />
      ) : (
        <>
          {error && <p className="error" role="alert">{error}</p>}
          <button type="button" className="danger" onClick={rotate} disabled={rotating}>Generiši novi API ključ</button>
        </>
      )}
    </>
  )
}
