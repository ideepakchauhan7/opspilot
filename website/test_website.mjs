import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import { resolve, extname } from 'node:path'
import { createRequire } from 'node:module'

const { chromium } = createRequire(import.meta.url)('playwright')
const root = process.env.WEBSITE_ROOT || fileURLToPath(new URL('./dist', import.meta.url))
const server = createServer(async (req, res) => {
  const pathname = decodeURIComponent(new URL(req.url, 'http://localhost').pathname)
  const target = resolve(root, '.' + (pathname === '/' ? '/index.html' : pathname))
  if (!target.startsWith(root + '/')) { res.writeHead(403).end(); return }
  try {
    const data = await readFile(target)
    const type = { '.html':'text/html', '.css':'text/css', '.md':'text/plain', '.svg':'image/svg+xml', '.png':'image/png' }[extname(target)]
    res.writeHead(200, { 'Content-Type':type || 'application/octet-stream' }).end(data)
  } catch { res.writeHead(404).end() }
})
let browser
try {
  await new Promise(done => server.listen(0, '127.0.0.1', done))
  browser = await chromium.launch({ executablePath:process.env.CHROME_PATH })
  const base = 'http://127.0.0.1:' + server.address().port
  for (const width of [1440, 390]) {
    const page = await browser.newPage({ viewport:{ width, height:1000 } })
    const errors = []
    page.on('pageerror', error => errors.push(error.message))
    for (const name of ['index','installation','downloads']) {
      await page.goto(base + '/' + name + '.html')
      assert.equal(await page.title(), 'OpsPilot')
      const pageBackground = await page.evaluate(() => {
        const bodyColor = getComputedStyle(document.body).backgroundColor
        return bodyColor === 'rgba(0, 0, 0, 0)'
          ? getComputedStyle(document.documentElement).backgroundColor : bodyColor
      })
      assert.equal(pageBackground, 'rgb(255, 255, 255)',
        name + ': page background')
      if (name === 'index') {
        const lowerBackgrounds = await page.locator('#how-it-works, #features, #self-hosted, #faq, .cta, footer')
          .evaluateAll(elements => elements.map(element => {
            for (let parent = element; parent; parent = parent.parentElement) {
              const color = getComputedStyle(parent).backgroundColor
              if (color !== 'rgba(0, 0, 0, 0)') return color
            }
          }))
        assert.equal(lowerBackgrounds.length, 6)
        assert.ok(lowerBackgrounds.every(color => color === 'rgb(255, 255, 255)'),
          'Every section below the opening hero has a white background')
      }
      assert.equal(await page.locator('link[rel="icon"]').getAttribute('href'), 'logo.svg')
      for (const logo of await page.locator('.brand-logo').all()) {
        assert.equal(await logo.getAttribute('src'), 'logo.png')
        assert.ok(await logo.evaluate(image => image.complete && image.naturalWidth > 0),
          name + ': brand logo loads')
      }
      assert.equal(await page.locator('h1').count(), 1)
      assert.ok(await page.locator('h1').isVisible())
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), name)
      for (const anchor of await page.locator('a[download]').all()) {
        const response = await page.request.get(new URL(await anchor.getAttribute('href'), page.url()).href)
        assert.equal(response.status(),200)
      }
    }
    assert.equal((await page.request.get(base + '/missing-page.html')).status(), 404)
    await page.goto(base)
    assert.equal(await page.getByRole('link', { name: /try.*demo|live.*demo/i }).count(), 0)
    await page.getByRole('link',{name:'Start self-hosting',exact:true}).click()
    await page.getByRole('heading',{name:'OpsPilot',exact:true}).waitFor()
    await page.goto(base)
    await page.screenshot({path:'/tmp/opspilot-website-' + width + '.png',fullPage:true})
    assert.deepEqual(errors,[])
    await page.close()
    console.log('PASS website width', width)
  }
} finally {
  await browser?.close()
  server.close()
}
