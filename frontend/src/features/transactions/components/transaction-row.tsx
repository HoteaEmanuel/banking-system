import { ArrowDownLeft, ArrowUpRight } from 'lucide-react'
import { Link } from 'react-router'
import type { TransactionResponse } from '@/api/generated/transaction/model'
import { formatMoney, formatWhen, humanize } from '@/lib/format'
import { cn } from '@/lib/utils'
import { TransactionStatusBadge } from './status-badge'

/** One line of an activity list. `mine` = the viewer's account numbers, used to tell sent from received. */
export function TransactionRow({ t, mine }: { t: TransactionResponse; mine: Set<string> }) {
  const outgoing = mine.has(t.senderAccountNumber)
  const Icon = outgoing ? ArrowUpRight : ArrowDownLeft
  return (
    <Link to={`/transactions/${t.id}`} className="flex items-center justify-between gap-3 py-3">
      <div className="flex items-center gap-3">
        <span className={cn('grid size-9 place-items-center rounded-lg', outgoing ? 'bg-secondary text-primary' : 'bg-emerald-100 text-emerald-700')}><Icon className="size-4" /></span>
        <div>
          <p className="text-sm font-semibold">{t.description || humanize(t.type)}</p>
          <p className="text-muted-foreground text-xs">{formatWhen(t.createdAt)}</p>
        </div>
      </div>
      <div className="space-y-1 text-right">
        <p className={cn('text-sm font-semibold tabular-nums', !outgoing && 'text-emerald-600')}>{outgoing ? '−' : '+'}{formatMoney(t.amount)}</p>
        <TransactionStatusBadge status={t.status} />
      </div>
    </Link>
  )
}
