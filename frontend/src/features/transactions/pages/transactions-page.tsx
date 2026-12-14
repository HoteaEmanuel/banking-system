import { useQueries } from '@tanstack/react-query'
import { useSearchParams } from 'react-router'
import { useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { getGetTransactionHistoryQueryKey, getTransactionHistory } from '@/api/generated/transaction/transaction-controller/transaction-controller'
import { TransactionResponseStatus, type TransactionResponse } from '@/api/generated/transaction/model'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { TransactionRow } from '@/features/transactions/components/transaction-row'
import { humanize, maskAccount } from '@/lib/format'

const statuses = ['ALL', ...Object.values(TransactionResponseStatus)] as const

export function TransactionsPage() {
  const [params, setParams] = useSearchParams()
  const accountsQ = useGetMyAccounts({ size: 50 })
  const accounts = accountsQ.data?.content ?? []
  const account = params.get('account') ?? 'ALL'
  const status = params.get('status') ?? 'ALL'
  const set = (k: string, v: string) => setParams((p) => { p.set(k, v); return p }, { replace: true })

  const shown = accounts.filter((a) => account === 'ALL' || a.accountNumber === account)
  const histories = useQueries({
    queries: shown.map((a) => ({
      queryKey: getGetTransactionHistoryQueryKey(a.accountNumber),
      queryFn: ({ signal }: { signal: AbortSignal }) => getTransactionHistory(a.accountNumber, undefined, signal),
    })),
  })
  const byId = new Map<string, TransactionResponse>()
  histories.forEach((h) => h.data?.forEach((t) => byId.set(t.id, t)))
  const rows = [...byId.values()]
    .filter((t) => status === 'ALL' || t.status === status)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
  const mine = new Set(accounts.map((a) => a.accountNumber))
  const loading = accountsQ.isLoading || histories.some((h) => h.isLoading)
  const failed = accountsQ.isError || histories.some((h) => h.isError)

  return (
    <>
      <PageHeader title="Transactions" description="Everything sent from your accounts." />
      <div className="mb-4 flex flex-wrap gap-2">
        <Button size="sm" variant={account === 'ALL' ? 'default' : 'outline'} onClick={() => set('account', 'ALL')}>All accounts</Button>
        {accounts.map((a) => (
          <Button key={a.id} size="sm" variant={a.accountNumber === account ? 'default' : 'outline'} onClick={() => set('account', a.accountNumber)}>
            {humanize(a.accountType)} · {maskAccount(a.accountNumber)}
          </Button>
        ))}
      </div>
      <div className="mb-4 flex flex-wrap gap-1.5">
        {statuses.map((s) => (
          <Button key={s} size="xs" variant={s === status ? 'secondary' : 'ghost'} onClick={() => set('status', s)}>
            {s === 'ALL' ? 'All statuses' : humanize(s)}
          </Button>
        ))}
      </div>
      {failed && <Alert variant="destructive"><AlertDescription>Could not load transactions.</AlertDescription></Alert>}
      <Card><CardContent className="divide-y">
        {loading && <Skeleton className="my-3 h-12 w-full" />}
        {!loading && rows.length === 0 && <p className="text-muted-foreground py-8 text-center text-sm">No transactions match.</p>}
        {rows.map((t) => <TransactionRow key={t.id} t={t} mine={mine} />)}
      </CardContent></Card>
      <p className="text-muted-foreground mt-3 text-xs">Shows transfers sent from your accounts. The list is not paged yet (the backend returns everything).</p>
    </>
  )
}
