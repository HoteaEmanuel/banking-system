import { Plus, Wallet } from 'lucide-react'
import { Link } from 'react-router'
import { useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { AccountStatusBadge } from '@/features/accounts/components/account-status-badge'
import { formatMoney, humanize, maskAccount } from '@/lib/format'

export function AccountsPage() {
  const q = useGetMyAccounts({ size: 50 })
  const accounts = q.data?.content ?? []
  return (
    <>
      <PageHeader title="Accounts" description="Everything you hold with us." actions={<Button render={<Link to="/accounts/new" />}><Plus />Open account</Button>} />
      {q.isError && <Alert variant="destructive"><AlertDescription>Could not load your accounts. Try refreshing the page.</AlertDescription></Alert>}
      {q.isLoading && <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">{[0, 1, 2].map((i) => <Skeleton key={i} className="h-36" />)}</div>}
      {q.isSuccess && accounts.length === 0 && (
        <Card><CardContent className="py-12 text-center">
          <p className="font-semibold">You have no accounts yet</p>
          <p className="text-muted-foreground mt-1 mb-4 text-sm">Open one to start sending and receiving money.</p>
          <Button render={<Link to="/accounts/new" />}>Open account</Button>
        </CardContent></Card>
      )}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {accounts.map((a) => (
          <Link key={a.id} to={`/accounts/${a.accountNumber}`}>
            <Card className="hover:border-primary/40 h-full transition-colors">
              <CardContent className="space-y-4">
                <div className="flex items-start justify-between">
                  <span className="bg-secondary text-primary grid size-10 place-items-center rounded-lg"><Wallet className="size-5" /></span>
                  <AccountStatusBadge status={a.accountStatus} />
                </div>
                <div>
                  <p className="text-sm font-semibold">{humanize(a.accountType)}</p>
                  <p className="text-muted-foreground text-xs">{maskAccount(a.accountNumber)}</p>
                </div>
                <p className="text-2xl font-semibold tabular-nums">{formatMoney(a.balance)}</p>
                <p className="text-muted-foreground text-xs">Daily limit {formatMoney(a.dailyTransactionLimit)}</p>
              </CardContent>
            </Card>
          </Link>
        ))}
      </div>
    </>
  )
}
