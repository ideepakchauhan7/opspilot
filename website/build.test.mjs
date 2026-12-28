import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { test } from 'node:test'

test('Node-only website has valid local links and excludes installation files', () => {
  const temporary = mkdtempSync(join(tmpdir(), 'opspilot-node-test-'))
  const output = join(temporary, 'site')
  const script = fileURLToPath(new URL('build.mjs', import.meta.url))
  try {
    const run = () => spawnSync(process.execPath, [script, '--output', output], { encoding: 'utf8' })
    const result = run()
    assert.equal(result.status, 0, result.stderr)
    const guides = JSON.parse(readFileSync(new URL('guides.json', import.meta.url)))
    assert.deepEqual(readdirSync(output).sort(), ['index.html', 'downloads.html', 'styles.css', 'logo.svg', 'logo.png',
      'license.txt', 'sources', ...Object.keys(guides).map(key => `${key}.html`)].sort())
    for (const name of readdirSync(output).filter(name => name.endsWith('.html'))) {
      const html = readFileSync(join(output, name), 'utf8')
      assert.ok(html.includes('<title>OpsPilot</title>'), name)
      assert.ok(html.includes('rel="icon" type="image/svg+xml" href="logo.svg"'), name)
      for (const [, href] of html.matchAll(/(?:href|src)="([^"]*)"/g)) {
        const url = new URL(href, `https://site.example/${name}`)
        if (url.origin !== 'https://site.example') continue
        const target = readFileSync(join(output, decodeURIComponent(url.pathname)), 'utf8')
        if (url.hash) assert.ok(target.includes(`id="${url.hash.slice(1)}"`), `${name}: ${href}`)
      }
    }
    assert.equal(readFileSync(join(output, 'logo.svg'), 'utf8'),
      readFileSync(new URL('logo.svg', import.meta.url), 'utf8'))
    assert.deepEqual(readFileSync(join(output, 'logo.png')),
      readFileSync(new URL('logo.png', import.meta.url)))
    const favicon = readFileSync(join(output, 'logo.svg'), 'utf8')
    assert.ok(favicon.includes('fill="#118d4f"'))
    assert.doesNotMatch(favicon, /<(?:radialGradient|linearGradient|filter)\b/)
    const before = readFileSync(join(output, 'index.html'), 'utf8')
    assert.notEqual(run().status, 0)
    assert.equal(readFileSync(join(output, 'index.html'), 'utf8'), before)
  } finally {
    rmSync(temporary, { recursive: true, force: true })
  }
})
