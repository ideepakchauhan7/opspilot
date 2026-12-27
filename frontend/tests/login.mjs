// Only called by the disposable realm test. No redirects leave the test server.
import { createRequire } from 'node:module'
import { randomBytes, createHash } from 'node:crypto'
import assert from 'node:assert/strict'

const { chromium } = createRequire(import.meta.url)('playwright')
const origin = process.env.LOGIN_ORIGIN
assert.match(origin, /^http:\/\/127\.0\.0\.1:\d+$/)
const password = process.env.LOGIN_TEMP_PASSWORD
delete process.env.LOGIN_TEMP_PASSWORD
const verifier = randomBytes(32).toString('base64url')
const endpoint = origin + '/realms/opspilot/protocol/openid-connect'
const query = new URLSearchParams({
  client_id: 'opspilot-ui', redirect_uri: 'http://localhost:8088/', response_type: 'code',
  scope: 'openid', code_challenge_method: 'S256',
  code_challenge: createHash('sha256').update(verifier).digest('base64url')
})
const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH })
try {
  const page = await browser.newPage()
  page.setDefaultTimeout(7000)
  await page.route('**/*', route => new URL(route.request().url()).origin === origin
    ? route.continue() : route.abort())
  await page.goto(endpoint + '/auth?' + query)
  await page.locator('#username').fill('opspilot-admin')
  await page.locator('#password').fill(password)
  await page.locator('#kc-login').click()
  await page.locator('#password-new').waitFor()
  const replacement = randomBytes(36).toString('base64url')
  await page.locator('#password-new').fill(replacement)
  await page.locator('#password-confirm').fill(replacement)
  const callback = page.waitForRequest('http://localhost:8088/**')
  await page.locator('form input[type=submit], form button[type=submit]').first().click({noWaitAfter:true})
  const code = new URL((await callback).url()).searchParams.get('code')
  assert.ok(code)
  const token = await page.request.post(endpoint + '/token', {form:{
    client_id:'opspilot-ui', grant_type:'authorization_code', redirect_uri:'http://localhost:8088/',
    code, code_verifier:verifier
  }})
  assert.equal(token.status(), 200)
  const { access_token } = await token.json()
  const claims = JSON.parse(Buffer.from(access_token.split('.')[1], 'base64url'))
  assert.ok(claims.realm_access.roles.includes('opspilot-admin'))
  assert.ok([claims.aud].flat().includes('opspilot-api'))
  // The disposable benchmark captures this pipe in memory. Never log its value.
  if (process.env.LOGIN_TOKEN_STDOUT === '1') process.stdout.write(access_token)
} finally {
  await browser.close()
}
