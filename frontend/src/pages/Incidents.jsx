import { useState } from 'react'
import { useApi, useResource } from '../api'
import { Badge, Choice, Field, Form, Notice, Pages, Rows } from '../components/Controls'
import { dateTime } from '../dateTime'

const levels = ['SEV1', 'SEV2', 'SEV3', 'SEV4']

function Analysis({ result }) {
  const { analysis, mode, evidence, warning } = result
  return <section className="panel"><h2>Investigation</h2>
    <Badge value={mode}/>{warning && <p>{warning}</p>}
    {[['Summary', [analysis.summary]], ['Hypotheses', analysis.hypotheses], ['Next steps', analysis.nextSteps]]
      .map(([name, items]) => <div key={name}>
        <h3>{name}</h3>
        {items.map((claim, index) => <p key={index}>{claim.text}
          <small>{claim.confidence} · Evidence {claim.evidenceIds.join(', ')}</small></p>)}
      </div>)}
    <h3>Limitations</h3>
    {analysis.limitations.map(item => <p key={item}>{item}</p>)}
    <details><summary>Evidence</summary>
      {evidence.map(item => <p key={item.id}>{item.id} · {item.text}</p>)}
    </details>
  </section>
}

function Detail({ id, engineer, refresh }) {
  const path = '/incidents/' + id
  const resource = useResource(path)
  const api = useApi()
  const [result, show] = useState(null)
  const detail = resource.data
  const item = detail?.incident
  const service = useResource(item && '/services/' + item.rootServiceId)
  async function update(action, values) {
    await api(path + '/' + action, 'PATCH', values)
    show(null)
    refresh()
    resource.refresh()
  }
  return <div>
    <Notice resource={resource}/>
    {item && <section className="panel">
      <Badge value={item.status}/><Badge value={item.severity}/>
      <h2>{item.title}</h2><small>{id}</small>
      <p>{detail.description}</p>
      <p>Root service · {service.data?.displayName || item.rootServiceId}</p>
      <p>Reported {dateTime(item.createdAt)}</p>
      {item.acknowledgedAt && <p>Acknowledged {dateTime(item.acknowledgedAt)}</p>}
      <details><summary>Impacted services ({detail.impactedCount})</summary>
        {detail.impactedServiceIds.map(value => <p key={value}>{value}</p>)}
      </details>
      {item.resolvedAt && <p>Resolved {dateTime(item.resolvedAt)} · {detail.resolutionNote}</p>}
      {engineer && <>
        {item.status === 'OPEN' && <Form label="Acknowledge" submit={() => update('acknowledge')}/>}
        {item.status === 'ACKNOWLEDGED' && <Form label="Resolve incident" submit={body => update('resolve',body)}>
          <label>Resolution note<textarea name="resolutionNote" maxLength={2000} required/></label>
        </Form>}
        <Form label="Investigate" success="" submit={async () => {
          show(null)
          show(await api(path + '/investigate', 'POST'))
        }}/>
      </>}
    </section>}
    {result && <Analysis result={result}/>}
  </div>
}

export default function Incidents({ engineer }) {
  const [page, setPage] = useState(0)
  const [status, filter] = useState('All')
  const [severity, choose] = useState('All')
  const [id, select] = useState('')
  const api = useApi()
  const query = new URLSearchParams({ page, size: 15 })
  if (status !== 'All') query.set('status', status)
  if (severity !== 'All') query.set('severity', severity)
  const list = useResource('/incidents?' + query, 15000)
  function change(set) {
    return event => { set(event.target.value); setPage(0); select('') }
  }
  return <>
    <h1>Incidents</h1>
    <div className="columns">
      <div>
        <section className="panel">
          <div className="filters">
            <Choice label="Status" value={status} onChange={change(filter)}
              options={['All','OPEN','ACKNOWLEDGED','RESOLVED']}/>
            <Choice label="Severity" value={severity} onChange={change(choose)} options={['All', ...levels]}/>
          </div>
          <Notice resource={list}/>
          <Rows data={list.data?.content} empty="No matching incidents.">{item =>
            <button className="row" key={item.id} onClick={() => select(item.id)} aria-pressed={item.id === id}>
              <span><Badge value={item.severity}/> {item.title}<small>{dateTime(item.createdAt)}</small></span>
              <Badge value={item.status}/>
            </button>}
          </Rows>
          <Pages data={list.data} page={page} setPage={setPage}/>
        </section>
        {engineer && <section className="panel"><h2>Report incident</h2>
          <Form label="Create incident" clear success="Incident recorded" submit={async values => {
            const created = await api('/incidents', 'POST', values)
            filter('All'); choose('All'); setPage(0); select(created.incident.id); list.refresh()
          }}>
            <Field label="Root service ID" name="rootServiceId" placeholder="Copy the UUID from Services"/>
            <Field name="title" label="Title" maxLength={200}/>
            <Choice name="severity" label="Severity" options={levels} defaultValue="SEV3"/>
            <label>Description<textarea name="description" required maxLength={2000}/></label>
          </Form>
        </section>}
      </div>
      {id ? <Detail id={id} key={id} engineer={engineer} refresh={list.refresh}/> :
        <section className="panel"><h2>Incident details</h2><p>Select an incident to review the timeline and affected services.</p></section>}
    </div>
  </>
}
