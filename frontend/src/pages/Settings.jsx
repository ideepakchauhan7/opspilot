import { useState } from 'react'
import { useApi, useResource } from '../api'
import { Choice, Field, Form, Notice } from '../components/Controls'

export function NewName({ label, path, onCreated }) {
  const api = useApi()
  return <section className="panel">
    <h2>{label}</h2>
    <Form label={label} clear submit={async values => onCreated(await api(path, 'POST', values))}>
      <Field name="name" label="Name" maxLength={120}/>
    </Form>
  </section>
}

export function Join({ refresh }) {
  const api = useApi()
  return <section className="panel"><h2>Join a workspace</h2>
    <Form label="Accept invitation" success="Joined. Check the workspace selector." clear submit={async values => {
      await api('/invitations/accept', 'POST', values)
      refresh()
    }}>
      <Field label="Invitation token" name="token" type="password" autoComplete="off" maxLength={43}/>
    </Form>
  </section>
}

const roles = ['VIEWER', 'ENGINEER', 'ADMIN']

export function Team({ base, project }) {
  const api = useApi()
  const members = useResource(base + '/members')
  const [invite, show] = useState(null)
  return <>
    <section className="panel">
      <h2>Invite to {project.name}</h2>
      <p>Use the verified email on the recipient’s Keycloak account. Share the one-time token privately.</p>
      <Form label="Generate invitation" success="" clear submit={async values => {
        show(await api(base + '/invitations', 'POST', { ...values, projectId: project.id }))
      }}>
        <Field label="Email" name="email" type="email"/>
        <Choice name="role" label="Project role" options={roles}/>
      </Form>
      {invite && <div className="receipt"><p>Expires {new Date(invite.expiresAt).toLocaleString()}</p>
        <code>{invite.token}</code><p>Invitation ID · {invite.id}</p>
        <button onClick={() => show(null)}>Hide token</button>
      </div>}
      <details><summary>Revoke an invitation</summary>
        <Form label="Revoke" success="Invitation revoked" submit={({ id }) =>
          api(base + '/invitations/' + encodeURIComponent(id), 'DELETE')}>
          <Field name="id" label="Invitation ID" key={invite?.id} defaultValue={invite?.id} pattern="[a-fA-F0-9-]{36}"/>
        </Form>
      </details>
    </section>
    <section className="panel"><h2>Workspace members</h2>
      <p>Workspace admins manage every project. For members, select an action for {project.name}.</p>
      <Notice resource={members}/>
      {members.data?.map(member => {
        const path = '/members/' + member.identityId
        const scoped = base + '/projects/' + project.id + path
        return <details key={member.identityId}>
          <summary>{member.role} · {member.identityId}
            <small>{member.role === 'ADMIN' ? 'ADMIN' : member.projectRoles[project.id] || 'No access'} · {project.name}</small></summary>
          {member.role === 'MEMBER' && member.projectRoles[project.id] && <>
            <Form label="Change project role" submit={async body => { await api(scoped, 'PATCH', body); members.refresh() }}>
              <Choice name="role" label="New project role" options={roles} defaultValue={member.projectRoles[project.id]}/>
            </Form>
            <Form label="Remove from project" success="Project membership removed"
              confirmText={'Remove this member from ' + project.name + '?'} submit={async () => { await api(scoped, 'DELETE'); members.refresh() }}/>
          </>}
          {member.role === 'MEMBER' && <>
            <Form label="Remove from workspace" confirmText="Remove this member from the workspace and all its projects?"
              submit={async () => { await api(base + path, 'DELETE'); members.refresh() }}/>
          </>}
        </details>
      })}
    </section>
  </>
}

function ProviderForm({ path, settings, refresh }) {
  const [provider, select] = useState(settings.provider || 'RULES')
  const api = useApi()
  return <>
    <p>Current provider · {settings.provider || 'Deployment default'} {settings.model}
      {settings.credentialConfigured && ' · Credential stored'}</p>
    <Form label="Save provider" submit={async values => {
      await api(path, 'PUT', values)
      refresh()
    }}>
      <Choice label="Analysis provider" name="provider" options={['RULES', 'OLLAMA', 'OPENAI']}
        value={provider} onChange={event => select(event.target.value)}/>
      {provider !== 'RULES' && <Field key={provider} label="Model" name="model" maxLength={128}
        defaultValue={provider === settings.provider ? settings.model : ''}/>}
      {provider === 'OLLAMA' && <p>Use a local model allowed by your installation administrator.</p>}
      {provider === 'OPENAI' && <>
        <p>OpenAI receives incident evidence and may charge your account. External access must be enabled by the operator.</p>
        <Field label="API key for this replacement" name="apiKey" type="password" autoComplete="off"/>
      </>}
      {settings.credentialConfigured && provider !== 'OPENAI' && <p>Saving removes this project’s API key.</p>}
    </Form>
    {settings.provider && <Form label="Restore deployment default"
      confirmText="Remove these settings and use the installation’s provider? It may send evidence externally."
      submit={async () => { await api(path, 'DELETE'); refresh() }}/>}
  </>
}

export function Admin({ project }) {
  const path = '/projects/' + project.id + '/ai'
  const settings = useResource(path)
  return <><h1>AI settings</h1>
    <section className="panel"><h2>{project.name}</h2>
      <Notice resource={settings}/>
      {settings.data && <ProviderForm path={path} settings={settings.data} refresh={settings.refresh}/>}
    </section></>
}
