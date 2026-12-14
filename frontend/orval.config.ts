import { defineConfig } from 'orval'

// One generated client per backend service. Specs are snapshotted in ./openapi so generation is
// offline and API changes show up in PR diffs (refresh them with `npm run api:sync`).
const service = (name: string) => ({
  input: { target: `./openapi/${name}.json` },
  output: {
    mode: 'tags-split' as const,
    target: `./src/api/generated/${name}`,
    schemas: `./src/api/generated/${name}/model`,
    client: 'react-query' as const,
    httpClient: 'axios' as const,
    clean: true,
    override: { mutator: { path: './src/api/client.ts', name: 'apiClient' } },
  },
})

// Zod schemas (carrying the Bean Validation rules) for forms and runtime response checks.
const zodFor = (name: string) => ({
  input: { target: `./openapi/${name}.json` },
  output: {
    mode: 'tags-split' as const,
    target: `./src/api/generated/${name}-zod`,
    client: 'zod' as const,
    fileExtension: '.zod.ts',
    clean: true,
  },
})

const names = ['auth', 'account', 'transaction', 'payment']
export default defineConfig(
  Object.fromEntries(names.flatMap((n) => [[n, service(n)], [`${n}-zod`, zodFor(n)]])),
)
