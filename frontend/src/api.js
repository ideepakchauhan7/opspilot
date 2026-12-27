import { createContext, useCallback, useContext, useEffect, useState } from 'react'

import { getAccessToken } from './auth'

export const ProjectContext = createContext(null)

export function useApi() {
  const project = useContext(ProjectContext)
  return useCallback((path, method = 'GET', body, signal) => {
    const scoped = /^\/(incidents|monitoring|services)(\/|\?|$)/.test(path)
    if (scoped && !project?.id) throw new Error('Select a project first')
    return api(path, {
      method, signal,
      headers: scoped ? { 'X-OpsPilot-Project': project.id } : {},
      ...(body === undefined ? {} : { body: JSON.stringify(body) })
    })
  }, [project])
}

async function api(path, options = {}) {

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

    const error = new Error(
      (data?.detail || `Request failed (${response.status})`)
      + (requestId ? ` — Request: ${requestId}` : '')
    )
    error.status = response.status
    throw error
  }

  return data
}


export function useResource(path, interval = 0) {
  const request = useApi()
  const [state, setState] = useState({})
  const [revision, setRevision] = useState(0)
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    const { signal } = controller
    let timer
    async function load() {
      try {
        const data = await request(path, 'GET', undefined, signal)
        if (!signal.aborted) setState({ path, data })
      } catch (error) {
        if (!signal.aborted) setState({ path, error: error.message, status: error.status })
      } finally {
        if (!signal.aborted && interval) timer = setTimeout(load, interval)
      }
    }
    load()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [path, interval, request, revision])
  return {
    ...(state.path === path ? state : { loading: Boolean(path) }),
    refresh: () => setRevision(value => value + 1)
  }
}
