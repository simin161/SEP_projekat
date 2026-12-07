import { errorMessage } from '../api/errorMessage'
import { useLoad } from '../common/useLoad'
import { adminApi } from './adminApi'
import { PLUGIN_STATUS_LABELS } from './labels'

export function PaymentMethodsPage() {
  const { data: methods, error, loading } = useLoad(adminApi.paymentMethods)

  return (
    <>
      <h1>Metode plaćanja</h1>
      <p className="hint">Sve metode koje PSP nudi i plug-in koji ih izvršava.</p>
      {loading && methods === null && <p>Učitavanje…</p>}
      {error !== null && <p className="error" role="alert">{errorMessage(error)}</p>}
      {methods !== null && (
        <table>
          <thead>
            <tr>
              <th scope="col">Metoda</th>
              <th scope="col">Šifra</th>
              <th scope="col">Valute</th>
              <th scope="col">Plug-in</th>
              <th scope="col">Status plug-ina</th>
            </tr>
          </thead>
          <tbody>
            {methods.map((method) => (
              <tr key={method.id}>
                <td>{method.name}</td>
                <td className="secret">{method.code}</td>
                <td>{method.currencies.join(', ')}</td>
                <td>{method.pluginCode}</td>
                <td>
                  <span className={`status status-${method.pluginStatus.toLowerCase()}`}>
                    {PLUGIN_STATUS_LABELS[method.pluginStatus]}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
