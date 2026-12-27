import { useState } from 'react'
import { useApi, useResource } from '../api'
import { Badge, Choice, Field, Form, Notice, Pages, Rows } from '../components/Controls'
import Policy from './Policy'

const environments = ['PRODUCTION', 'STAGING', 'DEVELOPMENT']

function Links({ label, items, select }) {
  return <><h3>{label}</h3>
    <Rows data={items} empty="None recorded.">{item =>
      <button key={item.id} className="row" onClick={() => select(item.id)}>{item.displayName}</button>}
    </Rows></>
}

function Service({ id, select, register, admin }) {
  const path = '/services/' + id
  const service = useResource(path)
  const graph = useResource(path + '/dependencies')
  const impact = useResource(path + '/impact')
  const api = useApi()
  return <div>
    <section className="panel">
      <Notice resource={service}/>
      <h2>{service.data?.displayName}</h2><code>{id}</code>
      <p>{service.data?.environment} · {service.data?.serviceKey}</p>
      <Notice resource={graph}/>
      <Links label="Depends on" items={graph.data?.providers} select={select}/>
      <Links label="Direct consumers" items={graph.data?.consumers} select={select}/>
      <Notice resource={impact}/>
      <Links label="Potential impact" items={impact.data?.impactedServices} select={select}/>
      {register && <details><summary>Add dependency</summary>
        <Form label="Connect" clear submit={async values => {
          await api(path + '/dependencies', 'POST', values)
          graph.refresh()
          impact.refresh()
        }}>
          <Field label="Provider service ID" name="providerServiceId"/>
        </Form>
      </details>}
    </section>
    {admin && <Policy id={id}/>}
  </div>
}

export default function Services({ register, admin }) {
  const api = useApi()
  const [environment, setEnvironment] = useState('PRODUCTION')
  const [status, setStatus] = useState('ACTIVE')
  const [prefix, search] = useState('')
  const [page, setPage] = useState(0)
  const [id, select] = useState('')
  const services = useResource('/services?' + new URLSearchParams({ environment, status, prefix, page, size: 20 }))
  function filter(set) {
    return event => { set(event.target.value); setPage(0); select('') }
  }
  return <>
    <h1>Services</h1>
    <div className="columns">
      <div>
        <section className="panel">
          <div className="filters">
            <Choice label="Environment" options={environments} value={environment} onChange={filter(setEnvironment)}/>
            <Choice label="Status" options={['ACTIVE', 'INACTIVE']} value={status} onChange={filter(setStatus)}/>
            <Field required={false} label="Service key prefix" value={prefix} onChange={filter(search)}/>
          </div>
          <Notice resource={services}/>
          <Rows data={services.data?.content} empty="No services match these filters.">{item =>
            <button key={item.id} className="row" aria-pressed={item.id === id} onClick={() => select(item.id)}>
              <span>{item.displayName}<small>{item.serviceKey}</small></span><Badge value={item.status}/>
            </button>}
          </Rows>
          <Pages data={services.data} page={page} setPage={setPage}/>
        </section>
        {register && <section className="panel">
          <h2>Register service</h2>
          <Form clear label="Register service" success="Registered. Open monitoring settings to configure checks."
            submit={async body => {
              const item = await api('/services', 'POST', { ...body, environment })
              setStatus('ACTIVE'); search(''); setPage(0); select(item.id); services.refresh()
            }}>
            <Field label="Display name" name="displayName" maxLength={150}/>
            <Field label="Service key" name="serviceKey" pattern={"[a-z][a-z0-9\\-]{0,62}"} placeholder="checkout-api"/>
            <p>Environment · {environment}</p>
          </Form>
        </section>}
      </div>
      {id ? <Service key={id} id={id} select={select} register={register} admin={admin}/> :
        <section className="panel"><h2>Service details</h2><p>Select a service to see its ID, dependencies and potential impact.</p></section>}
    </div>
  </>
}
