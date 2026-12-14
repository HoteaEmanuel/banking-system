const formatters = new Map<string, Intl.NumberFormat>()
export function formatMoney(n: number, currency = 'USD') {
  const c = currency.toUpperCase()
  if (!formatters.has(c)) formatters.set(c, new Intl.NumberFormat('en-US', { style: 'currency', currency: c }))
  return formatters.get(c)!.format(n)
}

export const maskAccount = (n: string) => `•••• ${n.slice(-4)}`

const day = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric' })
const time = new Intl.DateTimeFormat('en-US', { hour: '2-digit', minute: '2-digit', hour12: false })
export function formatWhen(iso: string, now = new Date()) {
  const d = new Date(iso)
  const same = (a: Date, b: Date) => a.toDateString() === b.toDateString()
  const yesterday = new Date(now.getTime() - 86_400_000)
  const label = same(d, now) ? 'Today' : same(d, yesterday) ? 'Yesterday' : day.format(d)
  return `${label}, ${time.format(d)}`
}

export const humanize = (s: string) => s.charAt(0) + s.slice(1).toLowerCase().replaceAll('_', ' ')
