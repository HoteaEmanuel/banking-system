import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { CircleAlert } from 'lucide-react'
import { useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { toast } from 'sonner'
import type { z } from 'zod'
import { messageOf } from '@/api/errors'
import { useCreateAccount } from '@/api/generated/account/account-controller/account-controller'
import { CreateAccountBody } from '@/api/generated/account-zod/account-controller/account-controller.zod'
import { useMe } from '@/api/generated/auth/auth-controller/auth-controller'
import { PageHeader } from '@/components/page-header'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { cn } from '@/lib/utils'

type Values = z.input<typeof CreateAccountBody>

const types = [
  { value: 'CURRENT', label: 'Current', hint: 'Everyday spending' },
  { value: 'SAVING', label: 'Saving', hint: 'Put money aside' },
  { value: 'FIXED_DEPOSIT', label: 'Fixed deposit', hint: 'Locked term' },
] as const

export function NewAccountPage() {
  const me = useMe({ query: { staleTime: 60_000 } })
  const navigate = useNavigate()
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const form = useForm<Values>({
    resolver: zodResolver(CreateAccountBody),
    values: { accountHolderName: me.data?.fullName ?? '', email: me.data?.email ?? '', phone: '', accountType: 'CURRENT', initialDeposit: undefined as unknown as number },
  })
  const create = useCreateAccount({
    mutation: {
      onSuccess: async (acc) => {
        await qc.invalidateQueries()
        toast.success('Account opened')
        navigate(`/accounts/${acc.accountNumber}`)
      },
      onError: (e) => setError(messageOf(e)),
    },
  })
  const { errors } = form.formState

  return (
    <>
      <PageHeader title="Open a new account" description="Choose the type and make a first deposit." />
      <Card className="max-w-2xl"><CardContent>
        <form noValidate onSubmit={form.handleSubmit((data) => { setError(null); create.mutate({ data }) })}>
          <FieldGroup>
            <Field data-invalid={!!errors.accountHolderName}>
              <FieldLabel htmlFor="name">Account holder name</FieldLabel>
              <Input id="name" aria-invalid={!!errors.accountHolderName} {...form.register('accountHolderName')} />
              <FieldError errors={[errors.accountHolderName]} />
            </Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field data-invalid={!!errors.email}>
                <FieldLabel htmlFor="email">Email</FieldLabel>
                <Input id="email" type="email" aria-invalid={!!errors.email} {...form.register('email')} />
                <FieldError errors={[errors.email]} />
              </Field>
              <Field data-invalid={!!errors.phone}>
                <FieldLabel htmlFor="phone">Phone</FieldLabel>
                <Input id="phone" type="tel" inputMode="numeric" autoComplete="tel-national" maxLength={10} placeholder="0712345678" aria-invalid={!!errors.phone}
                  {...form.register('phone', { onChange: (e) => { e.target.value = e.target.value.replace(/\D/g, '') } })} />
                <FieldError errors={[errors.phone]} />
              </Field>
            </div>
            <Field>
              <FieldLabel>Account type</FieldLabel>
              <Controller control={form.control} name="accountType" render={({ field }) => (
                <div className="grid gap-3 sm:grid-cols-3" role="radiogroup">
                  {types.map((t) => (
                    <button key={t.value} type="button" role="radio" aria-checked={field.value === t.value} onClick={() => field.onChange(t.value)}
                      className={cn('rounded-lg border p-3 text-left transition-colors', field.value === t.value ? 'border-primary bg-secondary ring-primary/30 ring-2' : 'hover:bg-muted')}>
                      <p className="text-sm font-semibold">{t.label}</p>
                      <p className="text-muted-foreground text-xs">{t.hint}</p>
                    </button>
                  ))}
                </div>
              )} />
            </Field>
            <Field data-invalid={!!errors.initialDeposit}>
              <FieldLabel htmlFor="deposit">Initial deposit ($)</FieldLabel>
              <Input id="deposit" type="number" step="0.01" inputMode="decimal" aria-invalid={!!errors.initialDeposit} {...form.register('initialDeposit', { valueAsNumber: true })} />
              <FieldError errors={[errors.initialDeposit?.message ? { message: 'Initial deposit must be positive' } : undefined]} />
            </Field>
            {error && <Alert variant="destructive"><CircleAlert /><AlertDescription>{error}</AlertDescription></Alert>}
            <div className="flex justify-end gap-2">
              <Button variant="outline" render={<Link to="/accounts" />}>Cancel</Button>
              <Button type="submit" disabled={create.isPending}>{create.isPending ? 'Opening…' : 'Open account'}</Button>
            </div>
          </FieldGroup>
        </form>
      </CardContent></Card>
    </>
  )
}
