// Amplify's static build uses Node only. Documentation inputs are explicitly listed.
import { readFile, mkdir, writeFile, mkdtemp, rename, rm } from 'node:fs/promises'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { Marked } from 'marked'

const root = fileURLToPath(new URL('../', import.meta.url))
const args = process.argv.slice(2)
if (args.length && (args.length !== 2 || args[0] !== '--output')) {
  throw new Error('Usage: node website/build.mjs [--output fresh-directory]')
}
const output = args.length ? resolve(args[1]) : join(root, 'website/dist')
const read = path => readFile(join(root, path), 'utf8')
const guides = JSON.parse(await read('website/guides.json'))
const escape = text => String(text).replace(/[&<>"']/g, char =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[char])
const repository = 'https://github.com/ideepakchauhan7/opspilot'

function page(title, content, home = false) {
  if (home) return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>OpsPilot</title>
<meta name="description" content="Open-source, self-hosted service monitoring and incident management with dependency impact and optional local AI investigation.">
<link rel="icon" type="image/svg+xml" href="logo.svg"><link rel="stylesheet" href="styles.css"><meta name="theme-color" content="#118d4f"></head>
<body class="home"><a class="skip" href="#main">Skip to content</a>${content}</body></html>`
  return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>OpsPilot</title>
<meta name="description" content="Open-source, self-hosted service monitoring and incident management with dependency impact and optional local AI investigation.">
<link rel="icon" type="image/svg+xml" href="logo.svg"><link rel="stylesheet" href="styles.css"><meta name="theme-color" content="#ffffff"></head>
<body${home ? ' class="home"' : ''}><a class="skip" href="#main">Skip to content</a>
<header class="top"><a class="brand" href="index.html"><img class="brand-logo" src="logo.png" alt="" width="29" height="29"> OpsPilot</a>
<nav aria-label="Main"><a href="installation.html">Docs</a><a href="downloads.html">Download</a><a href="${repository}">GitHub ↗</a></nav></header>
${content}
<footer><a class="brand" href="index.html"><img class="brand-logo" src="logo.png" alt="" width="29" height="29">OpsPilot</a><p>Self-hosted operations. Apache 2.0.</p>
<a href="license.txt">License</a><a href="installation.html#architecture">Architecture</a><a href="installation.html#upgrades-and-recovery">Get help</a></footer></body></html>`
}

function documentation(key, title, source) {
  const headings = []
  const used = new Set()
  const markdown = new Marked({ renderer: {
    heading({ tokens, depth }) {
      const html = this.parser.parseInline(tokens)
      const label = html.replace(/<[^>]*>/g, '').replace(/&amp;/g, '&')
      const base = label.toLowerCase().replace(/[^\w\s-]/g, '').trim().replace(/\s+/g, '-') || 'section'
      let id = base
      let suffix = 1
      while (used.has(id)) id = base + '_' + suffix++
      used.add(id)
      headings.push({ id, label })
      return `<h${depth} id="${id}">${html}</h${depth}>\n`
    }
  } })
  const rendered = markdown.parse(source)
  const links = Object.entries(guides).map(([slug, [label]]) =>
    `<a href="${slug}.html"${slug === key ? ' aria-current="page"' : ''}>${escape(label)}</a>`).join('')
  const toc = headings.map(({ id, label }) => `<li><a href="#${id}">${escape(label)}</a></li>`).join('')
  return page(title, `<div class="docs"><aside><p class="eyebrow">Documentation</p>
<nav aria-label="Guides">${links}</nav><a class="text-link" href="sources/README.md" download>Download this guide ↓</a></aside>
<main id="main" class="prose">${rendered}</main><aside class="toc"><p class="eyebrow">On this page</p><ul>${toc}</ul></aside></div>`)
}

const files = new Map([
  ['index.html', page('Incident response, on your infrastructure', await read('website/index.html'), true)],
  ['styles.css', await read('website/styles.css')],
  ['logo.svg', await read('website/logo.svg')],
  ['logo.png', await readFile(join(root, 'website/logo.png'))],
  ['license.txt', await read('LICENSE')]
])
for (const [key, [title, path]] of Object.entries(guides)) {
  const source = await read(path)
  files.set(`${key}.html`, documentation(key, title, source))
  files.set(`sources/README.md`, source)
}
files.set('downloads.html', page('Download', `<main id="main" class="prose standalone">
<h1>Download OpsPilot</h1><p class="lead">Get a versioned Docker source bundle from GitHub Releases.</p>
<div class="actions"><a class="button" href="${repository}/releases">Browse GitHub releases →</a>
<a class="text-link" href="${repository}">View source on GitHub ↗</a></div>
<p>Download a release's ZIP or tar.gz bundle and SHA256SUMS. The workflow-generated installation bundles differ from GitHub's automatic source snapshots.</p>
<h2>Install on your infrastructure</h2><p>Python 3, Docker Engine and Compose are required. Verify the archive checksums and extract one archive, then run these commands from its version directory.</p>
<pre><code>python3 scripts/verify_release.py
python3 scripts/install.py --start</code></pre><a href="installation.html">Follow the installation guide →</a>
<h2>Verification scope</h2><p>See the <a href="installation.html#verification-boundaries">verification boundaries</a> before installation.</p></main>`))

await mkdir(dirname(output), { recursive: true })
const stage = await mkdtemp(join(dirname(output), '.website-node-'))
try {
  for (const [name, content] of files) {
    const path = join(stage, name)
    await mkdir(dirname(path), { recursive: true })
    await writeFile(path, content)
  }
  // Refuse to replace an existing output or an arbitrary directory.
  await mkdir(output)
  for (const name of ['index.html', 'styles.css', 'logo.svg', 'logo.png', 'license.txt', 'downloads.html', 'sources',
    ...Object.keys(guides).map(key => `${key}.html`)]) {
    await rename(join(stage, name), join(output, name))
  }
} finally {
  await rm(stage, { recursive: true, force: true })
}
console.log(output)
