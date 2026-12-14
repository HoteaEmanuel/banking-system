import { zodResolver } from '@hookform/resolvers/zod'
import { useQueryClient } from '@tanstack/react-query'
import { CircleAlert } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useNavigate } from 'react-router'
import type { z } from 'zod'
import { messageOf, statusOf } from '@/api/errors'
import { useLogin } from '@/api/generated/auth/auth-controller/auth-controller'
import { LoginBody } from '@/api/generated/auth-zod/auth-controller/auth-controller.zod'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'

type Values = z.infer<typeof LoginBody>

function loginError(e: unknown) {
  switch (statusOf(e)) {
    case 401: return 'Invalid email or password.'
    case 403: return 'Your access is suspended. Please contact support.'
    case 429: return 'Too many failed attempts. Try again in a few minutes.'
    default: return messageOf(e)
  }
}

export function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const from = (location.state as { from?: string } | null)?.from ?? '/'

  const form = useForm<Values>({ resolver: zodResolver(LoginBody), defaultValues: { email: '', password: '' } })
  const login = useLogin({
    mutation: {
      onSuccess: async () => {
        await qc.invalidateQueries() // drop anything cached for a previous user
        navigate(from, { replace: true })
      },
      onError: (e) => setError(loginError(e)),
    },
  })

  const { errors } = form.formState
  return (
    <>
      <h1 className="text-3xl font-semibold tracking-tight">Welcome back</h1>
      <p className="text-muted-foreground mt-2 mb-7 text-sm">Sign in to manage your accounts.</p>
      <form
        noValidate
        onSubmit={form.handleSubmit((data) => { setError(null); login.mutate({ data }) })}
      >
        <FieldGroup>
          <Field data-invalid={!!errors.email}>
            <FieldLabel htmlFor="email">Email</FieldLabel>
            <Input id="email" type="email" autoComplete="email" placeholder="you@example.com" aria-invalid={!!errors.email} {...form.register('email')} />
            <FieldError errors={[errors.email]} />
          </Field>
          <Field data-invalid={!!errors.password}>
            <FieldLabel htmlFor="password">Password</FieldLabel>
            <Input id="password" type="password" autoComplete="current-password" aria-invalid={!!errors.password} {...form.register('password')} />
            <FieldError errors={[errors.password]} />
          </Field>
          {error && (
            <Alert variant="destructive">
              <CircleAlert />
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          )}
          <Button type="submit" className="w-full" disabled={login.isPending}>
            {login.isPending ? 'Signing in…' : 'Sign in'}
          </Button>
        </FieldGroup>
      </form>
      <p className="text-muted-foreground mt-6 text-center text-sm">
        No account yet? <Link className="text-primary font-semibold" to="/register">Create one</Link>
      </p>
    </>
  )
}
