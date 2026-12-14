import { Badge } from '@/components/ui/badge'
import { TransactionResponseStatus as S, type TransactionResponseStatus } from '@/api/generated/transaction/model'
import { cn } from '@/lib/utils'

const styles: Record<TransactionResponseStatus, { label: string; cls: string }> = {
  [S.COMPLETED]: { label: 'Completed', cls: 'bg-emerald-100 text-emerald-800' },
  [S.PENDING]: { label: 'Pending', cls: 'bg-slate-100 text-slate-700' },
  [S.PROCESSING]: { label: 'Processing', cls: 'bg-slate-100 text-slate-700' },
  [S.PENDING_VERIFICATION]: { label: 'Pending verification', cls: 'bg-amber-100 text-amber-800' },
  [S.FLAGGED]: { label: 'Flagged', cls: 'bg-amber-100 text-amber-800' },
  [S.FAILED]: { label: 'Failed', cls: 'bg-red-100 text-red-800' },
}

export function TransactionStatusBadge({ status }: { status: TransactionResponseStatus }) {
  const s = styles[status]
  return <Badge variant="secondary" className={cn('border-0', s.cls)}>{s.label}</Badge>
}
