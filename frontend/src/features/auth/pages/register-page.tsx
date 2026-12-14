import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { CircleAlert } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import type { z } from 'zod'
import { messageOf, statusOf } from '@/api/errors'
import { useLogin, useRegister } from '@/api/generated/auth/auth-controller/auth-controller'
import { RegisterBody, registerBodyPasswordMin } from '@/api/generated/auth-zod/auth-controller/auth-controller.zod'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'

type Values = z.infer<typeof RegisterBody>

export function RegisterPage() {
  const navigate = useNavigate()
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)

  const form = useForm<Values>({ resolver: zodResolver(RegisterBody), defaultValues: { fullName: '', email: '', password: '' } })
  const login = useLogin()
  const register = useRegister({
    mutation: {
      onSuccess: async (_user, { data }) => {
        // Registration does not start a session, so sign in right away with the same credentials
        try {
          await login.mutateAsync({ data: { email: data.email, password: data.password } })
          await qc.invalidateQueries()
          navigate('/', { replace: true })
        } catch {
          navigate('/login', { replace: true })
        }
      },
      onError: (e) => {
        if (statusOf(e) === 409) form.setError('email', { message: 'This email is already registered.' })
        else setError(messageOf(e))
      },
    },
  })

  const { errors } = form.formState
  const busy = register.isPending || login.isPending
  return (
    <>
      <h1 className="text-3xl font-semibold tracking-tight">Create your account</h1>
      <p className="text-muted-foreground mt-2 mb-7 text-sm">It takes a minute. You can open accounts right after.</p>
      <form noValidate onSubmit={form.handleSubmit((data) => { setError(null); register.mutate({ data }) })}>
        <FieldGroup>
          <Field data-invalid={!!errors.fullName}>
            <FieldLabel htmlFor="fullName">Full name</FieldLabel>
            <Input id="fullName" autoComplete="name" aria-invalid={!!errors.fullName} {...form.register('fullName')} />
            <FieldError errors={[errors.fullName]} />
          </Field>
          <Field data-invalid={!!errors.email}>
            <FieldLabel htmlFor="email">Email</FieldLabel>
            <Input id="email" type="email" autoComplete="email" placeholder="you@example.com" aria-invalid={!!errors.email} {...form.register('email')} />
            <FieldError errors={[errors.email]} />
          </Field>
          <Field data-invalid={!!errors.password}>
            <FieldLabel htmlFor="password">Password</FieldLabel>
            <Input id="password" type="password" autoComplete="new-password" aria-invalid={!!errors.password} {...form.register('password')} />
            {errors.password ? <FieldError errors={[errors.password]} /> : <FieldDescription>At least {registerBodyPasswordMin} characters.</FieldDescription>}
          </Field>
          {error && (
            <Alert variant="destructive">
              <CircleAlert />
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          )}
          <Button type="submit" className="w-full" disabled={busy}>{busy ? 'Creating account…' : 'Create account'}</Button>
        </FieldGroup>
      </form>
      <p className="text-muted-foreground mt-6 text-center text-sm">
        Already have an account? <Link className="text-primary font-semibold" to="/login">Sign in</Link>
      </p>
    </>
  )
}
