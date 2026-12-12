import { errorMessage } from '../api/errorMessage'
import { useLoad } from '../common/useLoad'
import { MERCHANT_ERRORS, merchantApi } from './merchantApi'
import { MethodRow } from './MethodRow'

export function MethodsPage() {
  const { data: methods, error, loading } = useLoad(merchantApi.methods)

  return (
    <>
      <h1>Metode plaćanja</h1>
      <p className="hint">
        Uključene metode kupci vide na stranici za plaćanje. Bar jedna metoda mora ostati uključena.
      </p>
      {loading && methods === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error, {}, MERCHANT_ERRORS)}</p>}
      {methods !== null && (
        <table>
          <thead>
            <tr>
              <th scope="col">Metoda</th>
              <th scope="col">Status</th>
              <th scope="col">Uključena</th>
            </tr>
          </thead>
          <tbody>
            {methods.map((method) => <MethodRow key={method.code} initial={method} />)}
          </tbody>
        </table>
      )}
    </>
  )
}
