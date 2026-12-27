import { useState } from 'react'
import { logout, realmRole } from './auth'
import { ProjectContext, useResource } from './api'
import { Notice } from './components/Controls'
import Overview from './pages/Overview'
import Services from './pages/Services'
import Incidents from './pages/Incidents'
import Monitoring from './pages/Monitoring'
import { Admin, Join, NewName, Team } from './pages/Settings'

function Switcher({ label, items, current, choose }) {
  if (!items?.length) return null
  return <label>{label}
    <select aria-label={label} value={current.id} onChange={event => choose(event.target.value)}>
      {items.map(item => <option value={item.id} key={item.id}>{item.name}</option>)}
    </select>
  </label>
}

function Dashboard({ workspace, workspaces, changeWorkspace, identity, realm }) {
  const [chosen, select] = useState('')
  const [page, go] = useState('Overview')
  const base = workspace && '/workspaces/' + workspace.id
  const projects = useResource(base && base + '/projects')
  const project = projects.data?.find(item => item.id === chosen) || projects.data?.[0]
  const admin = realm === 'ADMIN' && project?.role === 'ADMIN'
  const engineer = realm !== 'VIEWER' && ['ENGINEER', 'ADMIN'].includes(project?.role)
  const manage = workspace?.role === 'ADMIN'
  const pages = {
    Overview: <Overview navigate={go} register={realm === 'ADMIN' && engineer} />,
    Services: <Services register={realm === 'ADMIN' && engineer} admin={admin} />,
    Monitoring: <Monitoring />,
    Incidents: <Incidents engineer={engineer} />,
    ...(admin ? { 'AI settings': <Admin project={project} /> } : {})
  }
  const active = page in pages ? page : 'Overview'
  const setup = page === 'Workspace' || !project
  return <div className="layout">
    <aside>
      <div className="brand"><span>◉</span> OpsPilot</div>
      <Switcher label="Workspace" items={workspaces.data} current={workspace} choose={changeWorkspace}/>
      <Switcher label="Project" items={projects.data} current={project} choose={id => { select(id); go('Overview') }}/>
      <nav aria-label="Operations">
        {project && Object.keys(pages).map(name =>
          <button key={name} aria-current={!setup && active === name ? 'page' : undefined}
            onClick={() => go(name)}>{name}</button>)}
        <button aria-current={setup ? 'page' : undefined} onClick={() => go('Workspace')}>Workspace</button>
      </nav>
      <div className="account">{identity.username || identity.id}
        <small>{realm.toLowerCase()} · Keycloak</small>
        <button onClick={() => logout()}>Sign out</button>
      </div>
    </aside>
    <main key={project?.id || 'setup'}>
      <header><span>{workspace?.name || 'Setup'} {project && ' / ' + project.name}</span>
        {project && <span>{project.role.toLowerCase()} · project</span>}
      </header>
      <Notice resource={workspaces}/><Notice resource={projects}/>
      <ProjectContext.Provider value={project}>
        {setup ? <>
          <h1>{workspace ? 'Workspace' : 'Welcome to OpsPilot'}</h1>
          {!workspace && !workspaces.loading && <p>{realm === 'ADMIN'
            ? 'Create a workspace for your team, then add your first project.'
            : 'Ask your workspace administrator for an invitation token.'}</p>}
          {manage && !project && !projects.loading && <p>Create your first project to start registering services.</p>}
          <div className="columns">
            {manage && <NewName label="Create project" path={base + '/projects'} onCreated={item => {
              select(item.id); projects.refresh(); go('Services')
            }}/>}
            {realm === 'ADMIN' && <NewName label="Create workspace" path="/workspaces"
              onCreated={item => { changeWorkspace(item.id); workspaces.refresh() }}/>}
            <Join refresh={() => { workspaces.refresh(); projects.refresh() }}/>
          </div>
          {manage && project && <Team base={base} project={project}/>}
        </> : pages[active]}
      </ProjectContext.Provider>
    </main>
  </div>
}

export default function App() {
  const identity = useResource('/identity/me')
  const workspaces = useResource(identity.data && '/workspaces')
  const [id, choose] = useState('')
  const workspace = workspaces.data?.find(item => item.id === id) || workspaces.data?.[0]
  const realm = realmRole()
  if (!realm || !identity.data) return <main><h1>OpsPilot</h1><Notice resource={identity}/>
    {!realm && <p>A dashboard role is required. Contact your Keycloak administrator.</p>}
    <button onClick={() => logout()}>Sign out</button></main>
  return <Dashboard key={workspace?.id || 'new'} workspace={workspace} workspaces={workspaces}
    changeWorkspace={choose} realm={realm} identity={identity.data}/>
}
