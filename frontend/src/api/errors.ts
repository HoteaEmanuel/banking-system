import { isAxiosError } from 'axios'

/** HTTP status of a failed request, if there was a response. */
export const statusOf = (e: unknown) => (isAxiosError(e) ? e.response?.status : undefined)

/** Message from a Spring error body (`message`), falling back to a generic text. */
export function messageOf(e: unknown, fallback = 'Something went wrong. Please try again.') {
  if (isAxiosError(e)) {
    if (!e.response) return 'Cannot reach the server. Check your connection.'
    // Spring errors use `message`; the transaction service's problem+json uses `detail`
    const d = e.response.data as { message?: unknown; detail?: unknown } | undefined
    for (const m of [d?.detail, d?.message]) if (typeof m === 'string' && m) return m
  }
  return fallback
}
