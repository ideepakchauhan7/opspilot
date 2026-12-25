import { useResource } from '../api'

import { Feedback, Status } from '../components/Common'
import { dateTime } from '../dateTime'

export default function Overview({ navigate }) {

  const services = useResource('/monitoring?size=100', 5000)

  const incidents = useResource(
    '/incidents?status=OPEN&size=5',
    5000
  )

  const monitors = services.data?.content || []

  const healthy = monitors.filter(
    service => service.status === 'UP'
  ).length

  const unhealthy = monitors.filter(
    service => service.status === 'DOWN'
  ).length

  const metrics = [
    ['Monitored services', services.data?.totalElements],
    ['Healthy (loaded page)', healthy],
    ['Unhealthy (loaded page)', unhealthy],
    ['Open incidents', incidents.data?.totalElements]
  ]

  return (
    <>
      <h1>Operations overview</h1>

      <Feedback resource={services} />
      <Feedback resource={incidents} />

      <div className="metric-grid">

        {metrics.map(([label, value]) => (

          <section className="panel metric" key={label}>

            <small>{label}</small>

            <strong>{value ?? '—'}</strong>

          </section>
        ))}

      </div>

      <section className="panel">

        <div className="section-heading">

          <h2>Open incidents</h2>

          <button onClick={() => navigate('incidents')}>
            View incidents
          </button>

        </div>

        {!incidents.loading &&
          !incidents.data?.content.length && (
            <p>No open incidents.</p>
          )}

        {(incidents.data?.content || []).map(incident => (

          <div className="list-row" key={incident.id}>

            <div>
              <strong>{incident.title}</strong>
              <p>{dateTime(incident.createdAt)}</p>
            </div>

            <Status value={incident.severity} />

          </div>
        ))}

      </section>

      <section className="panel">

        <h2>Latest health observations</h2>

        {monitors.slice(0, 8).map(monitor => (

          <div className="list-row" key={monitor.serviceId}>

            <div>
              <small>{monitor.serviceId}</small>
              <p>{dateTime(monitor.lastCheckedAt)}</p>
            </div>

            <Status value={monitor.status} />

          </div>
        ))}

      </section>
    </>
  )
}