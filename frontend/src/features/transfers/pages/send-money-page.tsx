import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { Check, CircleAlert, CircleCheck, Clock, Loader2, ShieldAlert } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useLocation } from 'react-router'
import { z } from 'zod'
import { messageOf } from '@/api/errors'
import { useGetMyAccounts } from '@/api/generated/account/account-controller/account-controller'
import { useGetTransaction, useTransfer, useVerifyOTP } from '@/api/generated/transaction/transaction-controller/transaction-controller'
import { TransferBody, VerifyOTPBody } from '@/api/generated/transaction-zod/transaction-controller/transaction-controller.zod'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { InputOTP, InputOTPGroup, InputOTPSlot } from '@/components/ui/input-otp'
import { formatMoney, humanize, maskAccount } from '@/lib/format'
import { cn } from '@/lib/utils'

// Generated rules + the ones only the UI can state: sender and receiver differ, and the amount fits the sender's balance.
const makeSchema = (balanceOf: (accountNumber: string) => number | undefined) =>
  TransferBody.refine((v) => v.senderAccountNumber !== v.receiverAccountNumber, {
    path: ['receiverAccountNumber'],
    message: 'Choose a different account than the sender',
  }).refine((v) => v.amount <= (balanceOf(v.senderAccountNumber) ?? Infinity), {
    path: ['amount'],
    message: 'Amount is more than the available balance',
  })
type Values = z.input<ReturnType<typeof makeSchema>>
type Parsed = z.output<ReturnType<typeof makeSchema>>

type Step = 'details' | 'review' | 'result'
const steps = ['Details', 'Review', 'Confirm'] as const

function Stepper({ step }: { step: Step }) {
  const idx = step === 'details' ? 0 : step === 'review' ? 1 : 2
  return (
    <ol className="mb-6 flex items-center gap-3 text-sm">
      {steps.map((label, i) => (
        <li key={label} className="flex items-center gap-2">
          <span className={cn('grid size-6 place-items-center rounded-full text-xs font-semibold', i < idx ? 'bg-primary text-primary-foreground' : i === idx ? 'bg-primary text-primary-foreground ring-primary/25 ring-4' : 'bg-muted text-muted-foreground')}>
            {i < idx ? <Check className="size-3.5" /> : i + 1}
          </span>
          <span className={i === idx ? 'font-semibold' : 'text-muted-foreground'}>{label}</span>
          {i < steps.length - 1 && <span className="bg-border mx-1 h-px w-8" />}
        </li>
      ))}
    </ol>
  )
}

export function SendMoneyPage() {
  const location = useLocation()
  const qc = useQueryClient()
  const accountsQ = useGetMyAccounts({ size: 50 })
  const accounts = useMemo(() => (accountsQ.data?.content ?? []).filter((a) => a.accountStatus === 'ACTIVE'), [accountsQ.data])
  const preselected = (location.state as { from?: string } | null)?.from

  const [step, setStep] = useState<Step>('details')
  const [draft, setDraft] = useState<Parsed | null>(null)
  const [txId, setTxId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const schema = useMemo(() => makeSchema((n) => accounts.find((a) => a.accountNumber === n)?.balance), [accounts])
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    values: { senderAccountNumber: preselected ?? accounts[0]?.accountNumber ?? '', receiverAccountNumber: '', amount: undefined as unknown as number, description: '' },
  })
  const sender = accounts.find((a) => a.accountNumber === form.watch('senderAccountNumber'))
  const { errors } = form.formState

  const transfer = useTransfer({
    mutation: {
      onSuccess: (tx) => { setTxId(tx.id); setStep('result'); void qc.invalidateQueries() },
      onError: (e) => { setError(messageOf(e)); setStep('details') },
    },
  })

  // The saga settles asynchronously (fraud check over Kafka), so poll until the status leaves PENDING/PROCESSING
  const txQ = useGetTransaction(txId ?? '', {
    query: {
      enabled: !!txId,
      refetchInterval: (q) => (['PENDING', 'PROCESSING'].includes(q.state.data?.status ?? 'PROCESSING') ? 1000 : false),
    },
  })
  const tx = txQ.data

  const reset = () => { form.reset(); setDraft(null); setTxId(null); setError(null); setStep('details') }

  return (
    <>
      <PageHeader title="Send money" description="Transfers that look unusual need a one-time code." />
      <div className="max-w-2xl">
        <Stepper step={step} />

        {step === 'details' && (
          <Card><CardContent>
            <form noValidate onSubmit={form.handleSubmit((v) => { setError(null); setDraft(schema.parse(v)); setStep('review') })}>
              <FieldGroup>
                <Field data-invalid={!!errors.senderAccountNumber}>
                  <FieldLabel>From</FieldLabel>
                  <Controller control={form.control} name="senderAccountNumber" render={({ field }) => (
                    <div className="grid gap-2" role="radiogroup">
                      {accounts.length === 0 && <p className="text-muted-foreground text-sm">{accountsQ.isLoading ? 'Loading accounts…' : 'You have no active account to send from.'}</p>}
                      {accounts.map((a) => (
                        <button key={a.id} type="button" role="radio" aria-checked={field.value === a.accountNumber} onClick={() => field.onChange(a.accountNumber)}
                          className={cn('flex items-center justify-between rounded-lg border p-3 text-left transition-colors', field.value === a.accountNumber ? 'border-primary bg-secondary ring-primary/30 ring-2' : 'hover:bg-muted')}>
                          <span className="text-sm font-semibold">{humanize(a.accountType)} <span className="text-muted-foreground font-normal">· {maskAccount(a.accountNumber)}</span></span>
                          <span className="text-sm tabular-nums">{formatMoney(a.balance)}</span>
                        </button>
                      ))}
                    </div>
                  )} />
                  <FieldError errors={[errors.senderAccountNumber]} />
                </Field>
                <Field data-invalid={!!errors.receiverAccountNumber}>
                  <FieldLabel htmlFor="to">To (account number)</FieldLabel>
                  <Input id="to" inputMode="numeric" autoComplete="off" aria-invalid={!!errors.receiverAccountNumber} {...form.register('receiverAccountNumber')} />
                  <FieldError errors={[errors.receiverAccountNumber]} />
                </Field>
                <Field data-invalid={!!errors.amount}>
                  <FieldLabel htmlFor="amount">Amount ($)</FieldLabel>
                  <Input id="amount" type="number" step="0.01" min="0" max={sender?.balance} inputMode="decimal" aria-invalid={!!errors.amount} {...form.register('amount', { valueAsNumber: true })} />
                  {errors.amount ? <FieldError errors={[{ message: errors.amount.message?.includes('balance') ? `Amount is more than the available balance (${formatMoney(sender?.balance ?? 0)})` : 'Amount must be positive' }]} /> : sender && <FieldDescription>Available {formatMoney(sender.balance)}</FieldDescription>}
                </Field>
                <Field>
                  <FieldLabel htmlFor="desc">Description (optional)</FieldLabel>
                  <Input id="desc" maxLength={100} {...form.register('description')} />
                </Field>
                {error && <Alert variant="destructive"><CircleAlert /><AlertTitle>Transfer not sent</AlertTitle><AlertDescription>{error}</AlertDescription></Alert>}
                <div className="flex justify-end"><Button type="submit" disabled={accounts.length === 0}>Review transfer</Button></div>
              </FieldGroup>
            </form>
          </CardContent></Card>
        )}

        {step === 'review' && draft && (
          <Card><CardContent className="space-y-5">
            <div><p className="text-muted-foreground text-sm">You are sending</p><p className="text-4xl font-semibold tabular-nums">{formatMoney(draft.amount)}</p></div>
            <dl className="divide-y text-sm">
              {[
                ['From', sender ? `${humanize(sender.accountType)} · ${maskAccount(sender.accountNumber)}` : draft.senderAccountNumber],
                ['To', draft.receiverAccountNumber],
                ['Description', draft.description || '—'],
                ['Fee', formatMoney(0)],
              ].map(([k, v]) => <div key={k} className="flex justify-between py-3"><dt className="text-muted-foreground">{k}</dt><dd className="font-medium">{v}</dd></div>)}
            </dl>
            <div className="flex justify-end gap-2">
              <Button variant="outline" onClick={() => setStep('details')} disabled={transfer.isPending}>Back</Button>
              <Button disabled={transfer.isPending} onClick={() => transfer.mutate({ data: { ...draft, description: draft.description || undefined } })}>
                {transfer.isPending ? 'Sending…' : `Send ${formatMoney(draft.amount)}`}
              </Button>
            </div>
          </CardContent></Card>
        )}

        {step === 'result' && (
          <Card><CardContent className="py-8">
            {(!tx || tx.status === 'PENDING' || tx.status === 'PROCESSING') && (
              <div className="text-muted-foreground flex flex-col items-center gap-3 text-center"><Loader2 className="size-8 animate-spin" /><p className="text-sm">Checking your transfer…</p></div>
            )}
            {tx?.status === 'COMPLETED' && (
              <div className="flex flex-col items-center gap-2 text-center">
                <CircleCheck className="size-12 text-emerald-600" />
                <h2 className="text-xl font-semibold">Transfer completed</h2>
                <p className="text-3xl font-semibold tabular-nums">{formatMoney(tx.amount)}</p>
                <p className="text-muted-foreground text-sm">to {maskAccount(tx.receiverAccountNumber)} · Reference {tx.referenceNumber.slice(0, 8).toUpperCase()}</p>
                <div className="mt-4 flex gap-2"><Button variant="outline" render={<Link to={`/transactions/${tx.id}`} />}>View receipt</Button><Button onClick={reset}>Send another</Button></div>
              </div>
            )}
            {tx?.status === 'PENDING_VERIFICATION' && <OtpStep txId={tx.id} amount={tx.amount} to={tx.receiverAccountNumber} />}
            {tx?.status === 'FAILED' && (
              <div className="flex flex-col items-center gap-2 text-center">
                <CircleAlert className="text-destructive size-12" />
                <h2 className="text-xl font-semibold">Transfer failed</h2>
                <p className="text-muted-foreground text-sm">{tx.failureReason || 'The transfer could not be completed. Your money was returned.'}</p>
                <div className="mt-4 flex gap-2"><Button variant="outline" render={<Link to="/transactions" />}>See transactions</Button><Button onClick={reset}>Try again</Button></div>
              </div>
            )}
            {tx?.status === 'FLAGGED' && (
              <div className="flex flex-col items-center gap-2 text-center">
                <Clock className="size-12 text-amber-600" />
                <h2 className="text-xl font-semibold">Under review</h2>
                <p className="text-muted-foreground text-sm">We are reviewing this transfer. You will be notified when it is decided.</p>
                <Button className="mt-4" variant="outline" render={<Link to={`/transactions/${tx.id}`} />}>View transfer</Button>
              </div>
            )}
          </CardContent></Card>
        )}
      </div>
    </>
  )
}

function OtpStep({ txId, amount, to }: { txId: string; amount: number; to: string }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const form = useForm<z.infer<typeof VerifyOTPBody>>({ resolver: zodResolver(VerifyOTPBody), defaultValues: { otp: '' } })
  const verify = useVerifyOTP({
    mutation: {
      onSuccess: () => qc.invalidateQueries(), // the polled transaction query picks up the new status
      onError: (e) => { setError(messageOf(e, 'That code was not accepted.')); void qc.invalidateQueries() },
    },
  })
  return (
    <form noValidate className="mx-auto max-w-sm space-y-4 text-center" onSubmit={form.handleSubmit((data) => { setError(null); verify.mutate({ transactionId: txId, data }) })}>
      <ShieldAlert className="mx-auto size-10 text-amber-600" />
      <div><h2 className="text-xl font-semibold">Confirm with your code</h2><p className="text-muted-foreground text-sm">We flagged this transfer as unusual. Enter the 6-digit code we sent you for {formatMoney(amount)} → {maskAccount(to)}.</p></div>
      <Alert className="text-left"><AlertDescription>Check the code before you submit: one wrong code fails the transfer, refunds it and blocks the account.</AlertDescription></Alert>
      <Controller control={form.control} name="otp" render={({ field }) => (
        <div className="flex justify-center"><InputOTP maxLength={6} value={field.value} onChange={field.onChange} autoFocus>
          <InputOTPGroup>{[0, 1, 2, 3, 4, 5].map((i) => <InputOTPSlot key={i} index={i} />)}</InputOTPGroup>
        </InputOTP></div>
      )} />
      {form.formState.errors.otp && <p className="text-destructive text-sm">Enter all 6 digits</p>}
      {error && <Alert variant="destructive"><AlertDescription>{error}</AlertDescription></Alert>}
      <Button type="submit" className="w-full" disabled={verify.isPending}>{verify.isPending ? 'Confirming…' : 'Confirm transfer'}</Button>
    </form>
  )
}
