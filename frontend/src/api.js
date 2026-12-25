import { useEffect, useState } from 'react'

import { getAccessToken } from './auth'

export async function api(path, options = {}) {

  const token = await getAccessToken()

  const response = await fetch(`/api/v1${path}`, {
    ...options,

    headers: {
      Accept: 'application/json',

      ...(options.body !== undefined
        ? { 'Content-Type': 'application/json' }
        : {}),

      ...options.headers,

      Authorization: `Bearer ${token}`
    }
  })

  const text = await response.text()

  let data = null

  if (text) {

    try {
      data = JSON.parse(text)
    } catch {
      data = text
    }
  }

  if (!response.ok) {

    const requestId =
      response.headers.get('X-Request-Id')

    throw new Error(
      (data?.detail || `Request failed (${response.status})`)
      + (requestId ? ` — Request: ${requestId}` : '')
    )
  }

  return data
}

export function useResource(path, interval = 0) {

  const [state, setState] = useState({
    data: null,
    error: '',
    loading: true
  })

  const [revision, setRevision] = useState(0)

  useEffect(() => {

    if (!path) return

    let disposed = false
    let timer

    const controller = new AbortController()

    setState({
      data: null,
      error: '',
      loading: true
    })

    async function load() {

      try {

        const data = await api(path, {
          signal: controller.signal
        })

        if (!disposed) {

          setState({
            data,
            error: '',
            loading: false
          })
        }

      } catch (error) {

        if (!disposed) {

          setState(previous => ({
            ...previous,
            loading: false,
            error: error.message
          }))
        }

      } finally {

        if (!disposed && interval > 0) {
          timer = setTimeout(load, interval)
        }
      }
    }

    load()

    return () => {

      disposed = true

      controller.abort()

      clearTimeout(timer)
    }

  }, [path, interval, revision])

  return {
    ...state,

    refresh: () => setRevision(value => value + 1)
  }
}

export function query(path, parameters) {

  return `${path}?${new URLSearchParams(parameters)}`
}

export function post(path, body) {

  return api(path, {
    method: 'POST',

    ...(body !== undefined
      ? { body: JSON.stringify(body) }
      : {})
  })
}

export function patch(path, body) {

  return api(path, {
    method: 'PATCH',

    ...(body !== undefined
      ? { body: JSON.stringify(body) }
      : {})
  })
}