import { useState } from 'react'

export function Notice({ resource }) {
  if (resource.error) return <p role="alert" className="error">{resource.error}</p>
  if (resource.loading) return <p role="status">Loading…</p>
}

export function Form({ children, submit, label, success = 'Saved', clear = false, confirmText }) {
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  async function save(event) {
    event.preventDefault()
    if (pending || (confirmText && !window.confirm(confirmText))) return
    const form = event.currentTarget
    const values = Object.fromEntries(new FormData(form))
    form.querySelectorAll('input[type=password]').forEach(field => { field.value = '' })
    setPending(true)
    setError('')
    setMessage('')
    try {
      await submit(values)
      if (clear) form.reset()
      setMessage(success)
    } catch (failure) {
      setError(failure.message)
    } finally {
      setPending(false)
    }
  }
  return <form onSubmit={save} onChange={() => setMessage('')}>
    {children}
    <button className="primary" disabled={pending}>{pending ? 'Working…' : label}</button>
    {error && <div role="alert" className="error">{error}</div>}
    {message && <small role="status">{message}</small>}
  </form>
}

export function Field({ label, ...props }) {
  return <label>{label}<input required {...props} /></label>
}

export function Choice({ label, options, ...props }) {
  return <label>{label}<select {...props}>
    {options.map(value => <option key={value}>{value}</option>)}
  </select></label>
}

export function Pages({ data, page, setPage }) {
  if (!data || data.totalPages < 2) return null
  return <div className="pager">
    <button disabled={!page} onClick={() => setPage(page - 1)}>Previous</button>
    {page + 1} / {data.totalPages}
    <button disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</button>
  </div>
}

export function Badge({ value }) {
  return <span className={'badge ' + value}>{value || 'UNKNOWN'}</span>
}

export function Rows({ data, children, empty }) {
  if (!data) return null
  return data.length ? data.map(children) : <p>{empty}</p>
}
