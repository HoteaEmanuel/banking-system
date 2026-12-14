import {useQueryClient} from '@tanstack/react-query'
import {useState} from 'react'
import {useSearchParams} from 'react-router'
import {toast} from 'sonner'
import {messageOf} from '@/api/errors'
import {
    useBlock,
    useChangeRole,
    useListUsers,
    useMe,
    useUnblock
} from '@/api/generated/auth/auth-controller/auth-controller'
import type {UserResponse} from '@/api/generated/auth/model'
import {PageHeader} from '@/components/page-header'
import {Pager} from '@/components/pager'
import {Alert, AlertDescription} from '@/components/ui/alert'
import {Avatar, AvatarFallback} from '@/components/ui/avatar'
import {Badge} from '@/components/ui/badge'
import {Button} from '@/components/ui/button'
import {Card, CardContent} from '@/components/ui/card'
import {Skeleton} from '@/components/ui/skeleton'
import {cn} from '@/lib/utils'
import {ConfirmDialog} from '../components/confirm-dialog'

type Action = { kind: 'block' | 'unblock' | 'role'; user: UserResponse }
const initials = (n: string) => n.split(' ').map((p) => p[0]).slice(0, 2).join('').toUpperCase()

export function AdminUsersPage() {
    const [params, setParams] = useSearchParams()
    const page = Number(params.get('page') ?? 0)
    const qc = useQueryClient()
    const me = useMe({query: {staleTime: 60_000}})
    const q = useListUsers({page, size: 20})
    const [action, setAction] = useState<Action | null>(null)
    const [error, setError] = useState<string | null>(null)

    const done = (msg: string) => () => {
        toast.success(msg);
        setAction(null);
        void qc.invalidateQueries()
    }
    const fail = (e: unknown) => setError(messageOf(e))
    const block = useBlock({mutation: {onSuccess: done('User blocked'), onError: fail}})
    const unblock = useUnblock({mutation: {onSuccess: done('User unblocked'), onError: fail}})
    const role = useChangeRole({mutation: {onSuccess: done('Role changed'), onError: fail}})
    const busy = block.isPending || unblock.isPending || role.isPending

    function confirm() {
        if (!action) return
        setError(null)
        const userId = action.user.id
        if (action.kind === 'block') block.mutate({userId})
        else if (action.kind === 'unblock') unblock.mutate({userId})
        else role.mutate({userId, data: {role: action.user.role === 'ADMIN' ? 'CUSTOMER' : 'ADMIN'}})
    }

    const u = action?.user
    return (
        <>
            <PageHeader title="Users" description="Block, unblock and change roles."/>
            {q.isError &&
                <Alert variant="destructive"><AlertDescription>Could not load users.</AlertDescription></Alert>}
            <Card><CardContent className="divide-y">
                {q.isLoading && [0, 1, 2].map((i) => <Skeleton key={i} className="my-3 h-12 w-full"/>)}
                {q.data?.content.map((x) => {
                    const self = x.id === me.data?.id
                    return (
                        <div key={x.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
                            <div className="flex items-center gap-3">
                                <Avatar><AvatarFallback>{initials(x.fullName)}</AvatarFallback></Avatar>
                                <div><p className="text-sm font-semibold">{x.fullName}{self &&
                                    <span className="text-muted-foreground font-normal"> (you)</span>}</p><p
                                    className="text-muted-foreground text-xs">{x.email}</p></div>
                            </div>
                            <div className="flex items-center gap-2">
                                <Badge variant="secondary"
                                       className={cn('border-0', x.role === 'ADMIN' ? 'bg-violet-100 text-violet-800' : 'bg-slate-100 text-slate-700')}>{x.role === 'ADMIN' ? 'Admin' : 'Customer'}</Badge>
                                <Badge variant="secondary"
                                       className={cn('border-0', x.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-800' : 'bg-red-100 text-red-800')}>{x.status === 'ACTIVE' ? 'Active' : 'Blocked'}</Badge>
                                <Button size="sm" variant="outline" disabled={self} onClick={() => {
                                    setError(null);
                                    setAction({kind: 'role', user: x})
                                }}>{x.role === 'ADMIN' ? 'Make customer' : 'Make admin'}</Button>
                                {x.status === 'ACTIVE'
                                    ? <Button size="sm" variant="outline" disabled={self} onClick={() => {
                                        setError(null);
                                        setAction({kind: 'block', user: x})
                                    }}>Block</Button>
                                    : <Button size="sm" variant="outline" onClick={() => {
                                        setError(null);
                                        setAction({kind: 'unblock', user: x})
                                    }}>Unblock</Button>}
                            </div>
                        </div>
                    )
                })}
            </CardContent></Card>
            {q.data && <Pager page={q.data.page} onChange={(n) => setParams({page: String(n)})}/>}

            <ConfirmDialog
                open={!!action} busy={busy} error={error} onCancel={() => setAction(null)} onConfirm={confirm}
                destructive={action?.kind === 'block'}
                title={action?.kind === 'block' ? `Block ${u?.fullName}?` : action?.kind === 'unblock' ? `Unblock ${u?.fullName}?` : `Change ${u?.fullName}'s role?`}
                confirmLabel={action?.kind === 'block' ? 'Block user' : action?.kind === 'unblock' ? 'Unblock user' : u?.role === 'ADMIN' ? 'Make customer' : 'Make admin'}
            >
                {action?.kind === 'block' && 'They will be signed out and unable to sign in until unblocked.'}
                {action?.kind === 'unblock' && 'They will be able to sign in again.'}
                {action?.kind === 'role' && `${u?.fullName} will become ${u?.role === 'ADMIN' ? 'a customer and lose admin access' : 'an admin with access to every account'}. They are signed out and must log in again.`}
            </ConfirmDialog>
        </>
    )
}
