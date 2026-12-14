import { Ban, Plus, Send } from 'lucide-react'
import { Link, useParams } from 'react-router'
import { statusOf } from '@/api/errors'
import { useGetAccount, useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { useGetTransactionHistory } from '@/api/generated/transaction/transaction-controller/transaction-controller'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { AccountStatusBadge } from '@/features/accounts/components/account-status-badge'
import { TransactionRow } from '@/features/transactions/components/transaction-row'
import { formatMoney, humanize, maskAccount } from '@/lib/format'

const Fact = ({ label, children }: { label: string; children: React.ReactNode }) => (
  <div><p className="text-muted-foreground text-xs">{label}</p><p className="mt-0.5 text-sm font-semibold">{children}</p></div>
)

export function AccountDetailPage() {
  const { accountNumber = '' } = useParams()
  const q = useGetAccount(accountNumber)
  const history = useGetTransactionHistory(accountNumber)
  const mine = new Set([accountNumber])
  const recent = [...(history.data ?? [])].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).slice(0, 5)
  useGetMyAccounts({ size: 50 }) // warms the cache used by the other screens

  if (q.isError) {
    return statusOf(q.error) === 404
      ? <Alert variant="destructive"><AlertDescription>This account does not exist or is not yours. <Link className="underline" to="/accounts">Back to accounts</Link></AlertDescription></Alert>
      : <Alert variant="destructive"><AlertDescription>Could not load this account.</AlertDescription></Alert>
  }
  if (!q.data) return <Skeleton className="h-64 w-full" />
  const a = q.data
  const blocked = a.accountStatus !== 'ACTIVE'

  return (
    <>
      <PageHeader
        title={`${humanize(a.accountType)} account`}
        description={a.accountNumber}
        actions={<>
          <Button variant="outline" disabled={blocked} render={<Link to="/payments/top-up" state={{ from: a.accountNumber }} />}><Plus />Add funds</Button>
          <Button disabled={blocked} render={<Link to="/transfers/new" state={{ from: a.accountNumber }} />}><Send />Send money</Button>
        </>}
      />
      {blocked && <Alert variant="destructive" className="mb-6"><Ban /><AlertDescription>This account is {a.accountStatus.toLowerCase()}. Sending money is disabled; contact support to reactivate.</AlertDescription></Alert>}
      <div className="mb-6 grid gap-5 lg:grid-cols-3">
        <Card><CardContent className="space-y-2">
          <p className="text-muted-foreground text-xs">Balance</p>
          <p className="text-3xl font-semibold tabular-nums">{formatMoney(a.balance)}</p>
          <AccountStatusBadge status={a.accountStatus} />
        </CardContent></Card>
        <Card><CardContent className="space-y-2">
          <p className="text-muted-foreground text-xs">Daily limit</p>
          <p className="text-3xl font-semibold tabular-nums">{formatMoney(a.dailyTransactionLimit)}</p>
        </CardContent></Card>
        <Card><CardContent className="grid grid-cols-2 gap-4">
          <Fact label="Holder">{a.accountHolderName}</Fact>
          <Fact label="Phone">{a.phone}</Fact>
          <Fact label="Account">{maskAccount(a.accountNumber)}</Fact>
          <Fact label="Opened">{new Date(a.createdAt).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })}</Fact>
        </CardContent></Card>
      </div>
      <Card>
        <CardHeader className="flex items-center justify-between">
          <CardTitle>Activity</CardTitle>
          <Link className="text-primary text-xs font-semibold" to={`/transactions?account=${a.accountNumber}`}>View all</Link>
        </CardHeader>
        <CardContent className="divide-y">
          {history.isLoading && <Skeleton className="h-12 w-full" />}
          {history.isSuccess && recent.length === 0 && <p className="text-muted-foreground py-6 text-center text-sm">No activity on this account yet.</p>}
          {recent.map((t) => <TransactionRow key={t.id} t={t} mine={mine} />)}
        </CardContent>
      </Card>
    </>
  )
}
