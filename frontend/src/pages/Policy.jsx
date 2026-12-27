import { useState } from 'react'
import { useApi, useResource } from '../api'
import { Choice, Field, Form, Notice } from '../components/Controls'

function PolicyForm({ policy, endpoints, save }) {
  const [mode, choose] = useState(policy?.mode || 'PUSH')
  return <Form label="Save policy" submit={values => save({
    ...values,
    enabled: values.enabled === 'on',
    endpointId: values.endpointId || null,
    intervalSeconds: Number(values.intervalSeconds),
    failureThreshold: Number(values.failureThreshold),
    recoveryThreshold: Number(values.recoveryThreshold)
  })}>
    <Choice label="Monitoring mode" name="mode" options={['PUSH','PULL']} value={mode}
      onChange={event => choose(event.target.value)}/>
    <label className="check"><input type="checkbox" name="enabled" defaultChecked={policy?.enabled}/> Enabled</label>
    {mode === 'PULL' && <label>Approved endpoint<select name="endpointId" required defaultValue={policy?.endpointId || ''}>
      <option value="">Select an approved URL</option>
      {endpoints.map(item => <option key={item.id} value={item.id}>{item.url}</option>)}
    </select></label>}
    <Field label={mode === 'PULL' ? 'Interval in seconds' : 'Interval in seconds (sender controls push cadence)'}
      type="number" name="intervalSeconds" min={5} max={86400} defaultValue={policy?.intervalSeconds ?? 30}/>
    <Field label="Failures before outage" type="number" name="failureThreshold" min={1} max={20}
      defaultValue={policy?.failureThreshold ?? 3}/>
    <Field label="Successes before recovery" type="number" name="recoveryThreshold" min={1} max={20}
      defaultValue={policy?.recoveryThreshold ?? 2}/>
  </Form>
}

export default function Policy({ id }) {
  const path = '/services/' + id + '/monitoring'
  const settings = useResource(path)
  const api = useApi()
  const data = settings.data
  async function change(suffix, method, body) {
    await api(path + suffix, method, body)
    settings.refresh()
  }
  return <section className="panel"><h2>Monitoring settings</h2>
    <Notice resource={settings}/>
    {data && <>
      <details><summary>Approved health endpoints</summary>
        <p>Approve a public HTTP or HTTPS health URL with a plain path. Use push for private services.</p>
        <Form label="Approve endpoint" clear submit={values => change('/endpoints','POST',values)}>
          <Field type="url" name="url" label="Health URL" placeholder="https://status.example.org/health"/>
        </Form>
        {data.endpoints.map(item => <div className="row" key={item.id}>{item.url}
          {item.id === data.policy?.endpointId ? <small>In use</small> :
            <Form label="Revoke" confirmText="Revoke this endpoint?" submit={() => change('/endpoints/' + item.id,'DELETE')}/>}
        </div>)}
      </details>
      <details open><summary>{data.policy ? data.policy.mode + (data.policy.enabled ? ' · Enabled' : ' · Paused') : 'Set a monitoring policy'}</summary>
        {!data.policy && <p>Deployment settings apply until you save a policy. A disabled policy pauses monitoring.</p>}
        <PolicyForm key={JSON.stringify(data.policy)} policy={data.policy} endpoints={data.endpoints}
          save={body => change('', 'PUT', body)}/>
      </details>
      <details><summary>Push integrations</summary>
        <p>Use the Keycloak service account’s client ID and subject. Enable push to receive health events.</p>
        <Form label="Grant service access" clear submit={values => change('/grants','PUT',{ ...values, granted: true })}>
          <Field label="Client ID" name="clientId"/>
          <Field label="Subject ID" name="subjectId"/>
        </Form>
        {data.grants.map(({ clientId, subjectId }) => <div className="row" key={clientId + subjectId}>
          <div>{clientId}<small>{subjectId}</small></div>
          <Form label="Revoke" confirmText="Revoke this integration’s access?"
            submit={() => change('/grants','PUT',{ clientId, subjectId, granted: false })}/>
        </div>)}
      </details>
    </>}
  </section>
}
