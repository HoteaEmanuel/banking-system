import { ShieldX } from 'lucide-react'
import { Outlet } from 'react-router'
import { useMe } from '@/api/generated/auth/auth-controller/auth-controller'
import { Skeleton } from '@/components/ui/skeleton'

/** Admin screens are also enforced by the gateway and services; this only keeps customers from seeing a broken page. */
export function AdminGuard() {
  const me = useMe({ query: { staleTime: 60_000 } })
  if (me.isLoading) return <Skeleton className="h-40 w-full" />
  if (me.data?.role !== 'ADMIN') {
    return (
      <div className="text-muted-foreground mx-auto mt-16 flex max-w-sm flex-col items-center gap-2 text-center">
        <ShieldX className="size-10" />
        <p className="text-foreground font-semibold">Admins only</p>
        <p className="text-sm">You do not have access to this area.</p>
      </div>
    )
  }
  return <Outlet />
}
