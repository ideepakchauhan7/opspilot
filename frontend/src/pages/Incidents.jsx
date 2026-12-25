import { useState } from 'react'

import {
  useResource,
  query,
  post
} from '../api'

import { hasRole } from '../auth'

import DependencyGraph from '../components/DependencyGraph'

import { Feedback, Pagination, Status } from '../components/Common'
import { ENVIRONMENTS } from '../constants'
import { useAction } from '../useAction'

function ServiceDetail({ id, onSelect, refreshList }) {

  const details = useResource(
    `/services/${id}/dependencies`
  )

  const impact = useResource(
    `/services/${id}/impact`
  )

  const [providerId, setProviderId] = useState('')

  const action = useAction()

  async function connect(event) {

    event.preventDefault()

    await action.run(async () => {

      await post(`/services/${id}/dependencies`, {
        providerServiceId: providerId
      })

      setProviderId('')

      details.refresh()
      impact.refresh()
      refreshList()
    })
  }

  return (
    <section className="panel">

      <Feedback resource={details} />

      {details.data && (

        <>
          <h2>{details.data.service.displayName}</h2>

          <Status value={details.data.service.status} />

          <p className="mono">{id}</p>

          <p>
            {details.data.consumers.length} direct consumers ·{' '}
            {details.data.providers.length} direct providers
          </p>

          <DependencyGraph
            graph={details.data}
            onSelect={onSelect}
          />

          <h3>Potential downstream impact</h3>

          <Feedback resource={impact} />

          {impact.data && (

            <>
              <p>
                {impact.data.impactedCount} potentially impacted services
              </p>

              {impact.data.impactedServices.map(service => (

                <button
                  className="list-button"
                  key={service.id}
                  onClick={() => onSelect(service.id)}
                >
                  {service.serviceKey}
                </button>

              ))}
            </>
          )}

          {hasRole('opspilot-admin') && (

            <form onSubmit={connect}>

              <h3>Add upstream dependency</h3>

              <label>
                Provider service UUID

                <input
                  required
                  value={providerId}
                  onChange={event =>
                    setProviderId(event.target.value)
                  }
                />
              </label>

              <button disabled={action.busy}>
                Add dependency
              </button>

              {action.error && (
                <p className="error">{action.error}</p>
              )}

            </form>

          )}
        </>
      )}

    </section>
  )
}

export default function Services() {

  const [environment, setEnvironment] = useState('PRODUCTION')

  const [status, setStatus] = useState('ACTIVE')

  const [prefix, setPrefix] = useState('')

  const [page, setPage] = useState(0)

  const [selected, setSelected] = useState(null)

  const [key, setKey] = useState('')

  const [name, setName] = useState('')

  const action = useAction()

  const services = useResource(query('/services', {
    environment,
    status,
    prefix,
    page,
    size: 20
  }))

  async function register(event) {

    event.preventDefault()

    await action.run(async () => {

      const created = await post('/services', {
        serviceKey: key,
        displayName: name,
        environment
      })

      setKey('')
      setName('')
      setSelected(created.id)

      services.refresh()
    })
  }

  return (
    <>
      <h1>Service registry</h1>

      <section className="panel">

        <div className="filters">

          <select
            value={environment}
            onChange={event => {
              setEnvironment(event.target.value)
              setPage(0)
            }}
          >
            {ENVIRONMENTS.map(value => (
              <option key={value}>{value}</option>
            ))}
          </select>

          <select
            value={status}
            onChange={event => {
              setStatus(event.target.value)
              setPage(0)
            }}
          >
            <option>ACTIVE</option>
            <option>INACTIVE</option>
          </select>

          <input
            placeholder="Search service key"
            value={prefix}
            onChange={event => {
              setPrefix(event.target.value)
              setPage(0)
            }}
          />

        </div>

        <Feedback resource={services} />

        {(services.data?.content || []).map(service => (

          <button
            className="list-button"
            key={service.id}
            onClick={() => setSelected(service.id)}
          >

            <span>
              {service.displayName}
              {' · '}
              {service.serviceKey}
            </span>

            <Status value={service.status} />

          </button>
        ))}

        <Pagination
          data={services.data}
          page={page}
          setPage={setPage}
        />

      </section>

      {hasRole('opspilot-admin') && (

        <section className="panel">

          <h2>Register service</h2>

          <form onSubmit={register}>

            <label>
              Service key

              <input
                required
                value={key}
                pattern="[a-z][a-z0-9-]{0,62}"
                onChange={event => setKey(event.target.value)}
              />
            </label>

            <label>
              Display name

              <input
                required
                maxLength={150}
                value={name}
                onChange={event => setName(event.target.value)}
              />
            </label>

            <p>Environment: {environment}</p>

            <button disabled={action.busy}>
              Register
            </button>

            {action.error && (
              <p className="error">{action.error}</p>
            )}

          </form>

        </section>
      )}

      {selected && (

        <ServiceDetail
          key={selected}
          id={selected}
          onSelect={setSelected}
          refreshList={services.refresh}
        />

      )}
    </>
  )
}