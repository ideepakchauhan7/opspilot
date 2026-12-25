export function dateTime(value) {

  return value
    ? new Date(value).toLocaleString()
    : '—'
}
