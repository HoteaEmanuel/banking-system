import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { messageOf } from '@/api/errors'
import { useBlockAccount, useGetAllAccounts } from '@/api/generated/account/account-controller/account-controller'
import type { AccountResponseDTO } from '@/api/generated/account/model'
import { PageHeader } from '@/components/page-header'
import { Pager } from '@/components/pager'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { AccountStatusBadge } from '@/features/accounts/components/account-status-badge'
import { formatMoney, humanize } from '@/lib/format'
import { ConfirmDialog } from '../components/confirm-dialog'

export function AdminAccountsPage() {
  const [params, setParams] = useSearchParams()
  const page = Number(params.get('page') ?? 0)
  const qc = useQueryClient()
  const q = useGetAllAccounts({ page, size: 20 })
  const [target, setTarget] = useState<AccountResponseDTO | null>(null)
  const [error, setError] = useState<string | null>(null)
  const block = useBlockAccount({
    mutation: {
      onSuccess: () => { toast.success('Account blocked'); setTarget(null); void qc.invalidateQueries() },
      onError: (e) => setError(messageOf(e)),
    },
  })

  return (
    <>
      <PageHeader title="All accounts" description="Every account in the bank (admin only)." />
      {q.data && <p className="text-muted-foreground mb-4 text-sm"><span className="text-foreground text-2xl font-semibold tabular-nums">{q.data.page.totalElements}</span> accounts</p>}
      {q.isError && <Alert variant="destructive"><AlertDescription>Could not load accounts.</AlertDescription></Alert>}
      {q.isLoading && <Skeleton className="h-64 w-full" />}
      {q.data && (
        <Card><CardContent className="px-0">
          <Table>
            <TableHeader><TableRow><TableHead>Number</TableHead><TableHead>Holder</TableHead><TableHead>Type</TableHead><TableHead>Status</TableHead><TableHead className="text-right">Balance</TableHead><TableHead /></TableRow></TableHeader>
            <TableBody>
              {q.data.content.map((a) => (
                <TableRow key={a.id}>
                  <TableCell className="font-mono text-xs">{a.accountNumber}</TableCell>
                  <TableCell><p className="font-medium">{a.accountHolderName}</p><p className="text-muted-foreground text-xs">{a.email}</p></TableCell>
                  <TableCell>{humanize(a.accountType)}</TableCell>
                  <TableCell><AccountStatusBadge status={a.accountStatus} /></TableCell>
                  <TableCell className="text-right tabular-nums">{formatMoney(a.balance)}</TableCell>
                  <TableCell className="text-right">
                    {a.accountStatus === 'ACTIVE' && <Button size="sm" variant="outline" onClick={() => { setError(null); setTarget(a) }}>Block</Button>}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent></Card>
      )}
      {q.data && <Pager page={q.data.page} onChange={(n) => setParams({ page: String(n) })} />}

      <ConfirmDialog open={!!target} busy={block.isPending} error={error} destructive confirmLabel="Block account"
        title={`Block account ${target?.accountNumber}?`} onCancel={() => setTarget(null)}
        onConfirm={() => { if (target) { setError(null); block.mutate({ accountNumber: target.accountNumber }) } }}>
        {target?.accountHolderName} will not be able to send money from this account. There is no unblock action yet.
      </ConfirmDialog>
    </>
  )
}
