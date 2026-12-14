import { zodResolver } from '@hookform/resolvers/zod'
import { Elements, PaymentElement, useElements, useStripe } from '@stripe/react-stripe-js'
import { loadStripe } from '@stripe/stripe-js'
import { useQueryClient } from '@tanstack/react-query'
import { CircleAlert, CircleCheck, Loader2, Lock } from 'lucide-react'
import { useMemo, useRef, useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useLocation } from 'react-router'
import type { z } from 'zod'
import { messageOf } from '@/api/errors'
import { useGetAccount, useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { useCreatePayment } from '@/api/generated/payment/payments/payments'
import type { PaymentOrderResponse } from '@/api/generated/payment/model'
import { CreatePaymentBody } from '@/api/generated/payment-zod/payments/payments.zod'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { formatMoney, humanize, maskAccount } from '@/lib/format'
import { cn } from '@/lib/utils'

const publishableKey = import.meta.env.VITE_STRIPE_PUBLISHABLE_KEY as string | undefined
const stripePromise = publishableKey ? loadStripe(publishableKey) : null
const presets = [25, 50, 100, 250]

type Values = z.input<typeof CreatePaymentBody>

export function AddFundsPage() {
  const location = useLocation()
  const qc = useQueryClient()
  const accountsQ = useGetMyAccounts({ size: 50 })
  const accounts = useMemo(() => (accountsQ.data?.content ?? []).filter((a) => a.accountStatus === 'ACTIVE'), [accountsQ.data])
  const preselected = (location.state as { from?: string } | null)?.from

  const [order, setOrder] = useState<PaymentOrderResponse | null>(null)
  const [paid, setPaid] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const startBalance = useRef(0) // balance when the order was created, to notice the credit arriving

  const form = useForm<Values>({
    resolver: zodResolver(CreatePaymentBody),
    values: { accountNumber: preselected ?? accounts[0]?.accountNumber ?? '', amount: undefined as unknown as number, description: '' },
  })
  const { errors } = form.formState
  const account = accounts.find((a) => a.accountNumber === form.watch('accountNumber'))

  const create = useCreatePayment({
    mutation: {
      onSuccess: (o) => { startBalance.current = account?.balance ?? 0; setOrder(o) },
      onError: (e) => setError(messageOf(e)),
    },
  })

  const reset = () => { form.reset(); setOrder(null); setPaid(false); setError(null) }

  return (
    <>
      <PageHeader title="Add funds" description="Top up an account with your card. Payments are processed by Stripe." />
      <div className="max-w-2xl">
        {!stripePromise && (
          <Alert variant="destructive" className="mb-4"><CircleAlert /><AlertTitle>Card payments are not configured</AlertTitle>
            <AlertDescription>Set <code>VITE_STRIPE_PUBLISHABLE_KEY</code> (a <code>pk_test_…</code> key) in <code>frontend/.env.local</code> and restart the dev server.</AlertDescription></Alert>
        )}

        {!order && (
          <Card><CardContent>
            <form noValidate onSubmit={form.handleSubmit((data) => { setError(null); create.mutate({ data: { ...data, description: data.description || undefined } }) })}>
              <FieldGroup>
                <Field data-invalid={!!errors.accountNumber}>
                  <FieldLabel>Account</FieldLabel>
                  <Controller control={form.control} name="accountNumber" render={({ field }) => (
                    <div className="grid gap-2" role="radiogroup">
                      {accounts.length === 0 && <p className="text-muted-foreground text-sm">{accountsQ.isLoading ? 'Loading accounts…' : 'You have no active account to top up.'}</p>}
                      {accounts.map((a) => (
                        <button key={a.id} type="button" role="radio" aria-checked={field.value === a.accountNumber} onClick={() => field.onChange(a.accountNumber)}
                          className={cn('flex items-center justify-between rounded-lg border p-3 text-left transition-colors', field.value === a.accountNumber ? 'border-primary bg-secondary ring-primary/30 ring-2' : 'hover:bg-muted')}>
                          <span className="text-sm font-semibold">{humanize(a.accountType)} <span className="text-muted-foreground font-normal">· {maskAccount(a.accountNumber)}</span></span>
                          <span className="text-sm tabular-nums">{formatMoney(a.balance)}</span>
                        </button>
                      ))}
                    </div>
                  )} />
                  <FieldError errors={[errors.accountNumber]} />
                </Field>
                <Field data-invalid={!!errors.amount}>
                  <FieldLabel htmlFor="amount">Amount (EUR)</FieldLabel>
                  <Input id="amount" type="number" step="0.01" min="0" inputMode="decimal" aria-invalid={!!errors.amount} {...form.register('amount', { valueAsNumber: true })} />
                  <div className="flex gap-2">
                    {presets.map((p) => <Button key={p} type="button" size="sm" variant="outline" onClick={() => form.setValue('amount', p, { shouldValidate: true })}>€{p}</Button>)}
                  </div>
                  <FieldError errors={[errors.amount?.message ? { message: 'Amount must be positive' } : undefined]} />
                </Field>
                <Field>
                  <FieldLabel htmlFor="desc">Note (optional)</FieldLabel>
                  <Input id="desc" maxLength={100} {...form.register('description')} />
                </Field>
                {error && <Alert variant="destructive"><CircleAlert /><AlertTitle>Could not start the payment</AlertTitle><AlertDescription>{error}</AlertDescription></Alert>}
                <div className="flex justify-end"><Button type="submit" disabled={!stripePromise || create.isPending || accounts.length === 0}>{create.isPending ? 'Starting…' : 'Continue to payment'}</Button></div>
              </FieldGroup>
            </form>
          </CardContent></Card>
        )}

        {order && !paid && stripePromise && (
          <Card><CardContent className="space-y-5">
            <div className="flex items-end justify-between">
              <div><p className="text-muted-foreground text-sm">You are adding</p><p className="text-4xl font-semibold tabular-nums">{formatMoney(order.amount, order.currency)}</p></div>
              <p className="text-muted-foreground text-xs">Reference {order.referenceNumber}</p>
            </div>
            <Elements stripe={stripePromise} options={{ clientSecret: order.clientSecret, appearance: { theme: 'stripe', variables: { colorPrimary: '#1d3fa8', borderRadius: '10px' } } }}>
              <PayForm order={order} accountNumber={form.getValues('accountNumber')} onPaid={() => { setPaid(true); void qc.invalidateQueries() }} onBack={reset} />
            </Elements>
          </CardContent></Card>
        )}

        {order && paid && <Settling order={order} accountNumber={form.getValues('accountNumber')} startBalance={startBalance.current} onAgain={reset} />}
      </div>
    </>
  )
}

function PayForm({ order, accountNumber, onPaid, onBack }: { order: PaymentOrderResponse; accountNumber: string; onPaid: () => void; onBack: () => void }) {
  const stripe = useStripe()
  const elements = useElements()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function pay(e: React.FormEvent) {
    e.preventDefault()
    if (!stripe || !elements) return
    setBusy(true); setError(null)
    const { error: err } = await stripe.confirmPayment({
      elements,
      redirect: 'if_required', // cards finish in place; 3-D Secure style methods come back to this return_url
      confirmParams: { return_url: `${window.location.origin}/accounts/${accountNumber}` },
    })
    setBusy(false)
    if (err) setError(err.message ?? 'The payment was not completed.')
    else onPaid()
  }

  return (
    <form onSubmit={pay} className="space-y-4">
      <PaymentElement />
      {error && <Alert variant="destructive"><CircleAlert /><AlertDescription>{error}</AlertDescription></Alert>}
      <p className="text-muted-foreground flex items-center gap-1.5 text-xs"><Lock className="size-3" />Card data goes straight to Stripe. We only keep a reference.</p>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="outline" onClick={onBack} disabled={busy}>Back</Button>
        <Button type="submit" disabled={!stripe || busy}>{busy ? 'Paying…' : `Pay ${formatMoney(order.amount, order.currency)}`}</Button>
      </div>
    </form>
  )
}

/** Stripe confirmed the charge; the account is credited by the payment webhook, so watch the balance. */
function Settling({ order, accountNumber, startBalance, onAgain }: { order: PaymentOrderResponse; accountNumber: string; startBalance: number; onAgain: () => void }) {
  const [since] = useState(() => Date.now())
  const q = useGetAccount(accountNumber, {
    query: { refetchInterval: (query) => ((query.state.data?.balance ?? startBalance) > startBalance || Date.now() - since > 30_000 ? false : 2000) },
  })
  const credited = (q.data?.balance ?? startBalance) > startBalance
  const slow = !credited && Date.now() - since > 30_000

  return (
    <Card><CardContent className="py-8">
      <div className="flex flex-col items-center gap-2 text-center">
        {credited ? <CircleCheck className="size-12 text-emerald-600" /> : slow ? <CircleAlert className="size-12 text-amber-600" /> : <Loader2 className="text-muted-foreground size-10 animate-spin" />}
        <h2 className="text-xl font-semibold">{credited ? 'Funds added' : slow ? 'Payment received' : 'Waiting for confirmation…'}</h2>
        <p className="text-3xl font-semibold tabular-nums">{formatMoney(order.amount, order.currency)}</p>
        <p className="text-muted-foreground max-w-sm text-sm">
          {credited ? `New balance ${formatMoney(q.data?.balance ?? 0)}.` : slow ? 'Stripe has your payment. Crediting your account is taking longer than usual; it will appear shortly.' : 'Stripe accepted the card. We are waiting for it to confirm the payment to your account.'}
        </p>
        <div className="mt-4 flex gap-2">
          <Button variant="outline" render={<Link to={`/accounts/${accountNumber}`} />}>View account</Button>
          <Button onClick={onAgain}>Add more</Button>
        </div>
      </div>
    </CardContent></Card>
  )
}
