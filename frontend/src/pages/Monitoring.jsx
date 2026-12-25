import { useState } from 'react'

import {
  useResource,
  query
} from '../api'

import { Feedback, Pagination, Status } from '../components/Common'
import { dateTime } from '../dateTime'

function HealthDetail({ id }) {

  const health = useResource(
    `/monitoring/${id}`,
    5000
  )

  const service = useResource(`/services/${id}`)

  const data = health.data

  return (
    <section className="panel">

      <Feedback resource={health} />

      <Feedback resource={service} />

      <h2>
        {service.data?.displayName || 'Service health'}
      </h2>

      {data && (

        <>
          <Status value={data.status} />

          <p>Latest outcome: {data.lastOutcome}</p>

          <p>HTTP status: {data.lastHttpStatus ?? '—'}</p>

          <p>Latency: {data.lastLatencyMs ?? '—'} ms</p>

          <p>Consecutive failures: {data.consecutiveFailures}</p>

          <p>Consecutive successes: {data.consecutiveSuccesses}</p>

          <p>Last checked: {dateTime(data.lastCheckedAt)}</p>

          <p>Last outage: {dateTime(data.outageStartedAt)}</p>

          <p>Last recovery: {dateTime(data.lastRecoveredAt)}</p>

          <p>Last incident: {data.lastIncidentId || '—'}</p>
        </>

      )}

    </section>
  )
}

export default function Monitoring() {

  const [page, setPage] = useState(0)

  const [selected, setSelected] = useState(null)

  const health = useResource(query('/monitoring', {
    page,
    size: 20
  }), 5000)

  return (
    <>
      <h1>Service monitoring</h1>

      <p>Refresh interval: 5 seconds. Status reflects the latest observation.</p>

      <section className="panel">

        <Feedback resource={health} />

        <div className="table-scroll">

          <table>

            <thead>

              <tr>
                <th>Service UUID</th>
                <th>Health</th>
                <th>Latency</th>
                <th>Successful checks</th>
                <th>Last checked</th>
              </tr>

            </thead>

            <tbody>

              {(health.data?.content || []).map(item => (

                <tr key={item.serviceId}>

                  <td>

                    <button
                      className="text-button"
                      onClick={() => setSelected(item.serviceId)}
                    >
                      {item.serviceId.slice(0, 8)}…
                    </button>

                  </td>

                  <td><Status value={item.status} /></td>

                  <td>{item.lastLatencyMs ?? '—'} ms</td>

                  <td>

                    {item.totalChecks > 0

                      ? (
                          (
                            item.totalChecks
                              - item.totalFailedChecks
                          ) / item.totalChecks * 100
                        ).toFixed(1) + '%'

                      : '—'}

                  </td>

                  <td>{dateTime(item.lastCheckedAt)}</td>

                </tr>

              ))}

            </tbody>

          </table>

        </div>

        <Pagination
          data={health.data}
          page={page}
          setPage={setPage}
        />

      </section>

      {selected && (
        <HealthDetail key={selected} id={selected} />
      )}

    </>
  )
}