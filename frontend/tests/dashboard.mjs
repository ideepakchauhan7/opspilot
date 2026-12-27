// Run from frontend with Playwright available and CHROME_PATH optionally set.
import assert from 'node:assert/strict'
import { createRequire } from 'node:module'
import { createServer } from 'vite'

const { chromium } = createRequire(import.meta.url)('playwright')
const server = await createServer({
  server: { host: '127.0.0.1', port: 0 },
  plugins: [{
    name: 'fixture-login',
    enforce: 'pre',
    resolveId(id) { if (id === 'keycloak-js') return 'virtual:fixture' },
    load(id) {
      if (id === 'virtual:fixture') return `
        export default class Keycloak {
          authenticated = true
          token = 'fixture'
          realmAccess = {roles: ['opspilot-' + window.testRole]}
          async init() { return true }
          async updateToken() {}
        }`
    }
  }]
})
let browser
try {
  await server.listen()
  browser = await chromium.launch({ executablePath: process.env.CHROME_PATH })
  for (const role of ['admin','engineer','viewer']) {
    const page = await browser.newPage({ viewport: { width: role === 'viewer' ? 375 : 1280, height: 850 } })
    page.setDefaultTimeout(3500)
    const errors = []
    page.on('pageerror', error => errors.push(error.message))
    await page.addInitScript(value => { window.testRole = value }, role)
    const workspace = { id:'w', name:'Platform', role: role === 'admin' ? 'ADMIN' : 'MEMBER' }
    let expectedProject = 'p'
    const project = { id:'p', name:'Production', role:'ADMIN' }
    const service = { id:'svc', displayName:'Checkout', serviceKey:'checkout', status:'ACTIVE' }
    const blank = { content:[], totalPages:0, totalElements:0 }
    const routes = {
      '/identity/me': { username:'Operator' },
      '/workspaces': role === 'admin' ? [] : [workspace],
      '/workspaces/w/projects': role === 'admin' ? [] : [project],
      '/workspaces/w/members': [],
      '/services': { content:[service], totalElements:1, totalPages:1 },
      '/services/svc': service,
      '/services/svc/dependencies': { providers:[], consumers:[] },
      '/services/svc/impact': { impactedServices:[] },
      '/services/svc/monitoring': { policy:null, endpoints:[], grants:[] },
      '/monitoring': blank,
      '/incidents': blank,
      '/projects/p/ai': { provider:'RULES' }
    }
    await page.route('**/api/v1/**', async route => {
      const request = route.request()
      const path = new URL(request.url()).pathname.slice('/api/v1'.length)
      const headers = request.headers()
      if (headers.authorization !== 'Bearer fixture') errors.push('Token missing')
      if (/^\/(incidents|services|monitoring)/.test(path) && headers['x-opspilot-project'] !== expectedProject) errors.push(path)
      if (request.method() === 'POST' && ["/workspaces", "/workspaces/w/projects"].includes(path)) {
        const item = path === '/workspaces' ? workspace : project
        routes[path].push(item)
        if (item === project) routes[path].push({ id:'read', name:'Restricted', role:'VIEWER' })
        return route.fulfill({ json:item })
      }
      if (request.method() === 'PUT' && path.endsWith('/monitoring')) {
        routes[path].policy = request.postDataJSON()
        return route.fulfill({ status:204 })
      }
      if (!(path in routes) || request.method() !== 'GET') errors.push(path)
      return route.fulfill({ json: routes[path] ?? {} })
    })
    const click = text => page.getByRole('button', { name:text, exact:true }).click()
    try {
      await page.goto(server.resolvedUrls.local[0])
      if (role === 'admin') {
        for (const [label, item] of [['Create workspace',workspace],['Create project',project]]) {
          await page.getByRole('heading', { name:label, exact:true }).waitFor()
          await page.getByLabel('Name',{exact:true}).first().fill(item.name)
          await click(label)
        }
      }
      await click('Overview')
      await page.getByRole('heading',{name:/overview/i}).waitFor()
      await click('Services')
      await page.getByRole('button',{name:/Checkout/}).click()
      await page.locator('code').first().waitFor()
      assert.equal(await page.getByRole('heading',{name:/Register service/i}).count(), Number(role === 'admin'))
      assert.equal(await page.getByRole('button',{name:'AI settings'}).count(), Number(role === 'admin'))
      if (role === 'admin') {
        await page.getByRole('checkbox').check()
        await click('Save policy')
        await page.getByText(/PUSH.*Enabled/i).waitFor()
        assert.equal(routes['/services/svc/monitoring'].policy.endpointId, null)
        await click('AI settings')
        await page.getByText('Save provider').waitFor()
      }
      await click('Incidents')
      assert.equal(await page.getByRole('button',{name:'Create incident'}).count(), Number(role !== 'viewer'))
      await click('Monitoring')
      await page.getByRole('heading',{name:'Monitoring'}).waitFor()
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth))
      await click('Workspace')
      assert.equal(await page.getByRole('heading',{name:'Workspace members'}).count(), Number(role === 'admin'))
      if (role === 'admin') {
        expectedProject = 'read'
        await page.getByRole('combobox',{ name:'Project', exact:true }).selectOption('read')
        await page.getByRole('heading', {name:/overview/i}).waitFor()
        await click('Incidents')
        assert.equal(await page.getByRole('button',{name:'Create incident'}).count(), 0)
        await click('Services')
        await page.getByRole('button',{name:/Checkout/}).click()
        assert.equal(await page.getByRole('heading',{name:/Register service/i}).count(), 0)
        assert.equal(await page.getByRole('button',{name:'AI settings'}).count(), 0)
        assert.equal(await page.getByRole('button',{name:'Save policy'}).count(), 0)
      }
      assert.deepEqual(errors, [])
      console.log('PASS',role)
    } catch (error) {
      console.error(errors, (await page.locator('body').innerText()).slice(0,600))
      throw error
    } finally {
      await page.close()
    }
  }
} finally {
  await browser?.close()
  await server.close()
}
