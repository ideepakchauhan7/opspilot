import { useState } from 'react'

export function useAction() {

  const [busy, setBusy] = useState(false)

  const [error, setError] = useState('')

  async function run(operation) {

    setBusy(true)

    setError('')

    try {

      return await operation()

    } catch (exception) {

      setError(exception.message)

      return undefined

    } finally {

      setBusy(false)
    }
  }

  return { busy, error, run }
}
