import { useResource } from '../api'
import { Badge, Notice, Rows } from '../components/Controls'
import { dateTime } from '../dateTime'

export default function Overview({ navigate, register }) {
  const health = useResource('/monitoring?size=100', 15000)
  const open = useResource('/incidents?status=OPEN&size=5', 15000)
  const active = useResource('/incidents?status=ACKNOWLEDGED&size=5', 15000)
  const registry = useResource('/services?size=1')
  const checks = health.data?.content
  const down = checks?.filter(check => check.status === 'DOWN')
  const metrics = [
    ['Production services', registry.data?.totalElements, 'Services'],
    ['Monitored services', health.data?.totalElements, 'Monitoring'],
    ['Open incidents', open.data?.totalElements, 'Incidents'],
    ['Acknowledged', active.data?.totalElements, 'Incidents']
  ]
  return <>
    <h1>Operations overview</h1>
    {[health, open, active, registry].map((resource, index) => <Notice key={index} resource={resource}/>)}
    <div className="metrics">
      {metrics.map(([name, value, target]) => <button key={name} onClick={() => navigate(target)}>
        {name}<strong>{value ?? '—'}</strong>
      </button>)}
    </div>
    {register && registry.data?.totalElements === 0 && <section className="panel"><h2>Register a production service</h2>
      <p>Start in Services. An administrator can then configure pull checks or grant access to a sender.</p>
      <button onClick={() => navigate('Services')}>Go to services →</button></section>}
    <div className="columns">
      <section className="panel"><h2>Open incidents</h2>
        <Rows data={open.data?.content} empty="No open incidents.">{item =>
          <div className="row" key={item.id}><div>{item.title}<small>{dateTime(item.createdAt)}</small></div>
            <Badge value={item.severity}/></div>}</Rows>
      </section>
      <section className="panel"><h2>Service health</h2>
        {checks?.length > 0 && <p>{down.length} down across {checks.length} latest rows</p>}
        <Rows data={checks?.slice().sort((a,b) => Number(b.status === 'DOWN') - Number(a.status === 'DOWN')).slice(0,6)}
          empty="No checks recorded. Configure monitoring from Services.">{item =>
          <div className="row" key={item.serviceId}><div>{item.serviceId.slice(0,8)}
            <small>{dateTime(item.lastCheckedAt)}</small></div><Badge value={item.status}/></div>}</Rows>
      </section>
    </div>
  </>
}
