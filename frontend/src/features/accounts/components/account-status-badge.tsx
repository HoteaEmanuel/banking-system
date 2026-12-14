import { Badge } from '@/components/ui/badge'
import type { AccountResponseDTOAccountStatus } from '@/api/generated/account/model'
import { cn } from '@/lib/utils'

const cls: Record<AccountResponseDTOAccountStatus, string> = {
  ACTIVE: 'bg-emerald-100 text-emerald-800',
  BLOCKED: 'bg-red-100 text-red-800',
  CLOSED: 'bg-slate-100 text-slate-700',
}

export function AccountStatusBadge({ status }: { status: AccountResponseDTOAccountStatus }) {
  return <Badge variant="secondary" className={cn('border-0', cls[status])}>{status.charAt(0) + status.slice(1).toLowerCase()}</Badge>
}
