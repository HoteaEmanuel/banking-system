import { ArrowLeftRight, CreditCard, History, LayoutDashboard, ShieldCheck, Users, Wallet, type LucideIcon } from 'lucide-react'

export interface NavItem { to: string; label: string; icon: LucideIcon }

export const customerNav: NavItem[] = [
  { to: '/', label: 'Overview', icon: LayoutDashboard },
  { to: '/accounts', label: 'Accounts', icon: Wallet },
  { to: '/transfers/new', label: 'Send money', icon: ArrowLeftRight },
  { to: '/payments/top-up', label: 'Add funds', icon: CreditCard },
  { to: '/transactions', label: 'Transactions', icon: History },
]

export const adminNav: NavItem[] = [
  { to: '/admin/users', label: 'Users', icon: Users },
  { to: '/admin/accounts', label: 'All accounts', icon: ShieldCheck },
]

export const isActive = (pathname: string, to: string) => (to === '/' ? pathname === '/' : pathname === to || pathname.startsWith(to + '/'))
