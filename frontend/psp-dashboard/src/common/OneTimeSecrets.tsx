import { useState } from 'react'

export interface SecretItem {
  label: string
  value: string
}

interface OneTimeSecretsProps {
  title: string
  warning?: string
  items: SecretItem[]
  onDone: () => void
}

const HAND_OVER_WARNING = 'Ovi podaci se prikazuju samo sada. Sačuvajte ih i predajte klijentu bezbednim putem — kasnije '
  + 'ih nećete moći ponovo videti.'

export function OneTimeSecrets({ title, warning = HAND_OVER_WARNING, items, onDone }: OneTimeSecretsProps) {
  const [copied, setCopied] = useState<string | null>(null)

  async function copy(item: SecretItem) {
    try {
      await navigator.clipboard.writeText(item.value)
      setCopied(item.label)
    } catch {
      setCopied(null)
    }
  }

  return (
    <section className="card secrets" role="alertdialog" aria-labelledby="secrets-title" aria-describedby="secrets-warning">
      <h2 id="secrets-title">{title}</h2>
      <p id="secrets-warning" className="warning">{warning}</p>
      <dl className="details">
        {items.map((item) => (
          <div key={item.label} className="secret-row">
            <dt>{item.label}</dt>
            <dd>
              <span className="secret">{item.value}</span>
              <button type="button" className="secondary" onClick={() => copy(item)}>
                {copied === item.label ? 'Kopirano' : 'Kopiraj'}{' '}
                <span className="visually-hidden">{item.label}</span>
              </button>
            </dd>
          </div>
        ))}
      </dl>
      <div className="card-actions">
        <button type="button" onClick={onDone}>Sačuvao/la sam podatke</button>
      </div>
    </section>
  )
}
