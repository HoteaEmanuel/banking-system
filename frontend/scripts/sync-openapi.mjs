// Fetches each service's OpenAPI spec (directly, not through the gateway).
//   node scripts/sync-openapi.mjs          overwrite ./openapi (npm run api:sync)
//   node scripts/sync-openapi.mjs --check  fail if the running services differ from the committed snapshots (npm run api:check)
import { mkdir, readFile, writeFile } from 'node:fs/promises'

const services = { auth: 8087, account: 8081, transaction: 8082, payment: 8085 }
const check = process.argv.includes('--check')
let failed = false

for (const [name, port] of Object.entries(services)) {
  try {
    const res = await fetch(`http://localhost:${port}/v3/api-docs`)
    if (!res.ok) throw new Error(`HTTP ${res.status}`)
    const live = JSON.stringify(await res.json(), null, 2) + '\n'
    const file = `openapi/${name}.json`
    if (check) {
      const committed = await readFile(file, 'utf8').catch(() => '')
      if (committed !== live) throw new Error(`${file} is out of date: run "npm run api:sync" and commit it`)
      console.log(`✔ ${name} matches the snapshot`)
    } else {
      await mkdir('openapi', { recursive: true })
      await writeFile(file, live)
      console.log(`✔ ${name} (:${port})`)
    }
  } catch (e) {
    failed = true
    console.error(`✘ ${name} (:${port}): ${e.message}`)
  }
}
process.exit(failed ? 1 : 0)
