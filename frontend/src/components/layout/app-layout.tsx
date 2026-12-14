import { useQueryClient } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { useEffect } from 'react'
import { Navigate, Outlet, useLocation, useNavigate } from 'react-router'
import { useLogout, useMe } from '@/api/generated/auth/auth-controller/auth-controller'
import { Skeleton } from '@/components/ui/skeleton'
import { AppShell } from './app-shell'

/** Route guard + shell for every signed-in screen. The session is an HttpOnly cookie, so "signed in" = GET /auth/me works. */
export function AppLayout() {
  const location = useLocation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { data: user, error, isPending } = useMe({ query: { retry: false, staleTime: 60_000 } })
  const logout = useLogout()

  // The axios client fires this when any call comes back 401 (session expired mid-use)
  useEffect(() => {
    const onUnauthorized = () => { queryClient.clear(); navigate('/login', { replace: true }) }
    window.addEventListener('auth:unauthorized', onUnauthorized)
    return () => window.removeEventListener('auth:unauthorized', onUnauthorized)
  }, [navigate, queryClient])

  if (isPending) return <div className="space-y-4 p-8"><Skeleton className="h-8 w-64" /><Skeleton className="h-40 w-full" /></div>
  if (error) {
    if (isAxiosError(error) && error.response?.status === 401) return <Navigate to="/login" replace state={{ from: location.pathname }} />
    return <p className="text-destructive p-8 text-sm">Cannot reach the server. Try again in a moment.</p>
  }

  const onLogout = () => logout.mutate(undefined, { onSettled: () => { queryClient.clear(); navigate('/login', { replace: true }) } })
  return <AppShell user={user} onLogout={onLogout}><Outlet /></AppShell>
}
