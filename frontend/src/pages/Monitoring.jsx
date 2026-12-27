import { useState } from 'react'
import { useResource } from '../api'
import { Badge, Notice, Pages, Rows } from '../components/Controls'
import { dateTime } from '../dateTime'

function Check({ item }) {
  const service = useResource('/services/' + item.serviceId)
  return <details><summary><Badge value={item.status}/> {service.data?.displayName || item.serviceId}
    <small>{dateTime(item.lastCheckedAt)} · {item.lastLatencyMs ?? '—'} ms</small></summary>
    <Notice resource={service}/>
    <p>{service.data?.environment} · {item.serviceId}</p>
    <p>Last check · {item.lastOutcome} {item.lastHttpStatus}</p>
    <p>{item.totalChecks} checks · {item.totalFailedChecks} failures</p>
    <p>Failure streak · {item.consecutiveFailures} / Success streak · {item.consecutiveSuccesses}</p>
    <p>Outage began · {dateTime(item.outageStartedAt)}<br/>Last recovery · {dateTime(item.lastRecoveredAt)}</p>
    {item.lastIncidentId && <p>Last incident · {item.lastIncidentId}</p>}
  </details>
}

export default function Monitoring() {
  const [page, setPage] = useState(0)
  const checks = useResource('/monitoring?size=10&page=' + page, 15000)
  return <>
    <h1>Monitoring</h1>
    <section className="panel"><h2>Latest observations</h2>
      <p>Refreshes every 15 seconds. Services appear after their first observation.</p>
      <Notice resource={checks}/>
      <Rows data={checks.data?.content} empty="No observations yet. Check the service policy or sender grant in Services.">
        {item => <Check key={item.serviceId} item={item}/>}
      </Rows>
      <Pages data={checks.data} page={page} setPage={setPage}/>
    </section>
  </>
}
