import { useQueries } from '@tanstack/react-query'
import { ArrowDownLeft, ArrowUpRight, Plus, Send, ShieldAlert, Wallet } from 'lucide-react'
import { Link } from 'react-router'
import { useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { useMe } from '@/api/generated/auth/auth-controller/auth-controller'
import {
  getGetTransactionHistoryQueryKey,
  getTransactionHistory,
} from '@/api/generated/transaction/transaction-controller/transaction-controller'
import { TransactionResponseStatus } from '@/api/generated/transaction/model'
import type { TransactionResponse } from '@/api/generated/transaction/model'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { AccountStatusBadge } from '@/features/accounts/components/account-status-badge'
import { TransactionStatusBadge } from '@/features/transactions/components/status-badge'
import { formatMoney, formatWhen, humanize, maskAccount } from '@/lib/format'
import { cn } from '@/lib/utils'

const greeting = () => {
  const h = new Date().getHours()
  return h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening'
}

export function DashboardPage() {
  const me = useMe({ query: { staleTime: 60_000 } })
  const accountsQ = useGetMyAccounts({ size: 50 })
  const accounts = accountsQ.data?.content ?? []
  const mine = new Set(accounts.map((a) => a.accountNumber))

  // One history request per account; the endpoint is not paged, so we merge and take the latest few
  const histories = useQueries({
    queries: accounts.map((a) => ({
      queryKey: getGetTransactionHistoryQueryKey(a.accountNumber),
      queryFn: ({ signal }: { signal: AbortSignal }) => getTransactionHistory(a.accountNumber, undefined, signal),
    })),
  })
  const txLoading = accountsQ.isLoading || histories.some((h) => h.isLoading)
  const all = new Map<string, TransactionResponse>()
  histories.forEach((h) => h.data?.forEach((t) => all.set(t.id, t)))
  const recent = [...all.values()].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).slice(0, 6)
  const pending = [...all.values()].find((t) => t.status === TransactionResponseStatus.PENDING_VERIFICATION && mine.has(t.senderAccountNumber))

  const total = accounts.filter((a) => a.accountStatus === 'ACTIVE').reduce((s, a) => s + a.balance, 0)
  const firstName = me.data?.fullName.split(' ')[0]

  return (
    <>
      <PageHeader
        title={`${greeting()}${firstName ? `, ${firstName}` : ''}`}
        description="Here is what is happening with your money."
        actions={
          <>
            <Button variant="outline" render={<Link to="/payments/top-up" />}><Plus />Add funds</Button>
            <Button render={<Link to="/transfers/new" />}><Send />Send money</Button>
          </>
        }
      />

      {pending && (
        <Alert className="mb-6 border-amber-300 bg-amber-50">
          <ShieldAlert className="text-amber-600" />
          <AlertTitle>A transfer is waiting for your confirmation</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-3">
            <span>{formatMoney(pending.amount)} to {maskAccount(pending.receiverAccountNumber)} looked unusual. Enter the one-time code we sent you.</span>
            <Button size="sm" render={<Link to={`/transactions/${pending.id}`} />}>Confirm now</Button>
          </AlertDescription>
        </Alert>
      )}

      {accountsQ.isError ? (
        <Alert variant="destructive" className="mb-6"><AlertDescription>Could not load your accounts. Try refreshing the page.</AlertDescription></Alert>
      ) : (
        <div className="mb-6 grid gap-5 lg:grid-cols-5">
          <div className="from-primary to-[#142b78] rounded-xl bg-gradient-to-br p-6 text-white lg:col-span-3">
            <p className="text-sm opacity-80">Total available</p>
            {accountsQ.isLoading ? <Skeleton className="mt-2 h-12 w-64 bg-white/20" /> : <p className="mt-1 text-5xl font-semibold tabular-nums">{formatMoney(total)}</p>}
            <p className="mt-4 text-sm opacity-70">Across {accounts.filter((a) => a.accountStatus === 'ACTIVE').length} active account(s). Blocked and closed accounts are not counted.</p>
          </div>

          <Card className="lg:col-span-2">
            <CardHeader className="flex items-center justify-between">
              <CardTitle>Accounts</CardTitle>
              <Link className="text-primary text-xs font-semibold" to="/accounts">See all</Link>
            </CardHeader>
            <CardContent className="space-y-1">
              {accountsQ.isLoading && [0, 1, 2].map((i) => <Skeleton key={i} className="h-12 w-full" />)}
              {!accountsQ.isLoading && accounts.length === 0 && (
                <div className="text-muted-foreground py-6 text-center text-sm">
                  <p>You have no accounts yet.</p>
                  <Button size="sm" className="mt-3" render={<Link to="/accounts/new" />}>Open an account</Button>
                </div>
              )}
              {accounts.slice(0, 4).map((a) => (
                <Link key={a.id} to={`/accounts/${a.accountNumber}`} className="hover:bg-muted flex items-center justify-between rounded-lg p-2.5">
                  <div className="flex items-center gap-3">
                    <span className="bg-secondary text-primary grid size-9 place-items-center rounded-lg"><Wallet className="size-4" /></span>
                    <div>
                      <p className="text-sm font-semibold">{humanize(a.accountType)}</p>
                      <p className="text-muted-foreground text-xs">{maskAccount(a.accountNumber)}</p>
                    </div>
                  </div>
                  <div className="space-y-1 text-right">
                    <p className="text-sm font-semibold tabular-nums">{formatMoney(a.balance)}</p>
                    <AccountStatusBadge status={a.accountStatus} />
                  </div>
                </Link>
              ))}
            </CardContent>
          </Card>
        </div>
      )}

      <Card>
        <CardHeader className="flex items-center justify-between">
          <CardTitle>Recent activity</CardTitle>
          <Link className="text-primary text-xs font-semibold" to="/transactions">View all</Link>
        </CardHeader>
        <CardContent className="divide-y">
          {txLoading && [0, 1, 2].map((i) => <Skeleton key={i} className="my-3 h-10 w-full" />)}
          {!txLoading && recent.length === 0 && <p className="text-muted-foreground py-6 text-center text-sm">No transactions yet.</p>}
          {recent.map((t) => {
            const outgoing = mine.has(t.senderAccountNumber)
            const Icon = outgoing ? ArrowUpRight : ArrowDownLeft
            return (
              <Link key={t.id} to={`/transactions/${t.id}`} className="flex items-center justify-between gap-3 py-3">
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
          })}
        </CardContent>
      </Card>
    </>
  )
}
