import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { ShieldAlert } from 'lucide-react'
import { useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useParams } from 'react-router'
import { toast } from 'sonner'
import type { z } from 'zod'
import { messageOf, statusOf } from '@/api/errors'
import { useGetTransaction, useVerifyOTP } from '@/api/generated/transaction/transaction-controller/transaction-controller'
import { VerifyOTPBody } from '@/api/generated/transaction-zod/transaction-controller/transaction-controller.zod'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Field, FieldError } from '@/components/ui/field'
import { InputOTP, InputOTPGroup, InputOTPSlot } from '@/components/ui/input-otp'
import { Skeleton } from '@/components/ui/skeleton'
import { TransactionStatusBadge } from '@/features/transactions/components/status-badge'
import { formatMoney, humanize } from '@/lib/format'

type Values = z.infer<typeof VerifyOTPBody>

const Row = ({ label, children }: { label: string; children: React.ReactNode }) => (
  <div className="flex justify-between gap-4 py-3 text-sm"><span className="text-muted-foreground">{label}</span><span className="text-right font-medium">{children}</span></div>
)

export function TransactionDetailPage() {
  const { transactionId = '' } = useParams()
  const qc = useQueryClient()
  const q = useGetTransaction(transactionId)
  const [error, setError] = useState<string | null>(null)
  const form = useForm<Values>({ resolver: zodResolver(VerifyOTPBody), defaultValues: { otp: '' } })
  const verify = useVerifyOTP({
    mutation: {
      onSuccess: async () => { await qc.invalidateQueries(); toast.success('Code accepted') },
      onError: async (e) => { setError(messageOf(e, 'That code was not accepted.')); await qc.invalidateQueries() },
    },
  })

  if (q.isError) {
    return <Alert variant="destructive"><AlertDescription>{statusOf(q.error) === 404 ? 'Transaction not found.' : 'Could not load this transaction.'} <Link className="underline" to="/transactions">Back</Link></AlertDescription></Alert>
  }
  if (!q.data) return <Skeleton className="h-64 w-full" />
  const t = q.data

  return (
    <>
      <PageHeader title={t.description || humanize(t.type)} description={`Reference ${t.referenceNumber}`} actions={<TransactionStatusBadge status={t.status} />} />
      <div className="grid max-w-3xl gap-5">
        {t.status === 'PENDING_VERIFICATION' && (
          <Card className="border-amber-300"><CardContent>
            <div className="mb-4 flex gap-3"><ShieldAlert className="mt-0.5 size-5 text-amber-600" />
              <div><p className="font-semibold">Confirm this transfer</p><p className="text-muted-foreground text-sm">It looked unusual, so we sent a 6-digit code. Enter it to release the money.</p></div></div>
            <form noValidate onSubmit={form.handleSubmit((data) => { setError(null); verify.mutate({ transactionId: t.id, data }) })} className="space-y-4">
              <Field data-invalid={!!form.formState.errors.otp}>
                <Controller control={form.control} name="otp" render={({ field }) => (
                  <InputOTP maxLength={6} value={field.value} onChange={field.onChange} autoFocus>
                    <InputOTPGroup>{[0, 1, 2, 3, 4, 5].map((i) => <InputOTPSlot key={i} index={i} />)}</InputOTPGroup>
                  </InputOTP>
                )} />
                <FieldError errors={[form.formState.errors.otp]} />
              </Field>
              {error && <Alert variant="destructive"><AlertTitle>Not confirmed</AlertTitle><AlertDescription>{error}</AlertDescription></Alert>}
              <Alert><AlertDescription>Careful: a wrong code cancels the transfer, refunds the money, and may block the account.</AlertDescription></Alert>
              <Button type="submit" disabled={verify.isPending}>{verify.isPending ? 'Confirming…' : 'Confirm transfer'}</Button>
            </form>
          </CardContent></Card>
        )}
        <Card><CardContent className="divide-y">
          <Row label="Amount"><span className="text-lg font-semibold tabular-nums">{formatMoney(t.amount)}</span></Row>
          <Row label="From">{t.senderAccountNumber}</Row>
          <Row label="To">{t.receiverAccountNumber}</Row>
          <Row label="Type">{humanize(t.type)}</Row>
          <Row label="Created">{new Date(t.createdAt).toLocaleString()}</Row>
          {t.completedAt && <Row label="Completed">{new Date(t.completedAt).toLocaleString()}</Row>}
          {t.failureReason && <Row label="Failure reason"><span className="text-destructive">{t.failureReason}</span></Row>}
        </CardContent></Card>
      </div>
    </>
  )
}
