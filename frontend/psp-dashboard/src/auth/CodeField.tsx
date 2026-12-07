interface CodeFieldProps {
  id: string
  value: string
  onChange: (value: string) => void
}

export function CodeField({ id, value, onChange }: CodeFieldProps) {
  return (
    <div className="field">
      <label htmlFor={id}>Kod iz aplikacije</label>
      <input
        id={id}
        className="code-input"
        inputMode="numeric"
        autoComplete="one-time-code"
        pattern="\d{6}"
        maxLength={6}
        required
        value={value}
        onChange={(e) => onChange(e.target.value.replace(/\D/g, ''))}
      />
      <span className="hint">6 cifara iz Google ili Microsoft Authenticator aplikacije</span>
    </div>
  )
}
