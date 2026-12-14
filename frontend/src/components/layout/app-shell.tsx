import { Bell, Landmark, LogOut } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link, useLocation, useMatches } from 'react-router'
import type { UserResponse } from '@/api/generated/auth/model'
import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Separator } from '@/components/ui/separator'
import {
  Sidebar, SidebarContent, SidebarFooter, SidebarGroup, SidebarGroupLabel, SidebarHeader, SidebarInset,
  SidebarMenu, SidebarMenuButton, SidebarMenuItem, SidebarProvider, SidebarTrigger,
} from '@/components/ui/sidebar'
import { adminNav, customerNav, isActive, type NavItem } from './nav-config'

const initials = (name: string) => name.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]!.toUpperCase()).join('')

/** Presentational shell (sidebar + top bar). AppLayout feeds it the signed-in user. */
export function AppShell({ user, onLogout, children }: { user: UserResponse; onLogout: () => void; children: ReactNode }) {
  const { pathname } = useLocation()
  const matches = useMatches()
  const title = [...matches].reverse().map((m) => (m.handle as { title?: string } | undefined)?.title).find(Boolean) ?? ''

  const group = (label: string, items: NavItem[]) => (
    <SidebarGroup>
      <SidebarGroupLabel>{label}</SidebarGroupLabel>
      <SidebarMenu>
        {items.map(({ to, label, icon: Icon }) => (
          <SidebarMenuItem key={to}>
            <SidebarMenuButton isActive={isActive(pathname, to)} render={<Link to={to} />}>
              <Icon /> <span>{label}</span>
            </SidebarMenuButton>
          </SidebarMenuItem>
        ))}
      </SidebarMenu>
    </SidebarGroup>
  )

  return (
    <SidebarProvider>
      <Sidebar>
        <SidebarHeader>
          <Link to="/" className="flex items-center gap-2.5 px-2 py-2 text-[17px] font-semibold text-white">
            <span className="bg-primary grid size-8 place-items-center rounded-lg"><Landmark className="size-4" /></span>
            Banking
          </Link>
        </SidebarHeader>
        <SidebarContent>
          {group('Banking', customerNav)}
          {user.role === 'ADMIN' && group('Administration', adminNav)}
        </SidebarContent>
        <SidebarFooter>
          <DropdownMenu>
            <DropdownMenuTrigger className="hover:bg-sidebar-accent flex w-full items-center gap-3 rounded-xl border border-sidebar-border p-2 text-left outline-none">
              <Avatar className="size-9"><AvatarFallback className="bg-secondary text-primary text-xs font-bold">{initials(user.fullName)}</AvatarFallback></Avatar>
              <span className="min-w-0 flex-1 leading-tight">
                <span className="block truncate text-sm font-semibold text-white">{user.fullName}</span>
                <span className="block truncate text-xs opacity-70">{user.email}</span>
              </span>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="start" className="w-56">
              <DropdownMenuItem onClick={onLogout}><LogOut /> Sign out</DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </SidebarFooter>
      </Sidebar>
      <SidebarInset>
        <header className="bg-background/80 sticky top-0 z-10 flex h-14 items-center gap-2 border-b px-4 backdrop-blur">
          <SidebarTrigger />
          <Separator orientation="vertical" className="h-5" />
          <span className="text-muted-foreground text-sm">{title}</span>
          <Button variant="ghost" size="icon" className="ml-auto" aria-label="Notifications"><Bell /></Button>
        </header>
        <main className="mx-auto w-full max-w-5xl flex-1 p-6 md:p-8">{children}</main>
      </SidebarInset>
    </SidebarProvider>
  )
}
