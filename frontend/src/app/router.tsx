import { createBrowserRouter } from 'react-router'
import { AppLayout } from '@/components/layout/app-layout'
import { AuthLayout } from '@/components/layout/auth-layout'
import { NotFoundPage } from '@/components/layout/not-found-page'
import { LoginPage } from '@/features/auth/pages/login-page'
import { RegisterPage } from '@/features/auth/pages/register-page'
import { DashboardPage } from '@/features/dashboard/pages/dashboard-page'
import { AccountDetailPage } from '@/features/accounts/pages/account-detail-page'
import { AccountsPage } from '@/features/accounts/pages/accounts-page'
import { NewAccountPage } from '@/features/accounts/pages/new-account-page'
import { TransactionDetailPage } from '@/features/transactions/pages/transaction-detail-page'
import { TransactionsPage } from '@/features/transactions/pages/transactions-page'
import { SendMoneyPage } from '@/features/transfers/pages/send-money-page'
import { AddFundsPage } from '@/features/payments/pages/add-funds-page'
import { AdminGuard } from '@/features/admin/components/admin-guard'
import { AdminAccountsPage } from '@/features/admin/pages/admin-accounts-page'
import { AdminUsersPage } from '@/features/admin/pages/admin-users-page'

// `handle.title` feeds the top bar.
export const router = createBrowserRouter([
  {
    element: <AuthLayout />,
    children: [
      { path: '/login', element: <LoginPage /> },
      { path: '/register', element: <RegisterPage /> },
    ],
  },
  {
    element: <AppLayout />,
    children: [
      { index: true, element: <DashboardPage />, handle: { title: 'Overview' } },
      { path: 'accounts', element: <AccountsPage />, handle: { title: 'Accounts' } },
      { path: 'accounts/new', element: <NewAccountPage />, handle: { title: 'Open account' } },
      { path: 'accounts/:accountNumber', element: <AccountDetailPage />, handle: { title: 'Account' } },
      { path: 'transfers/new', element: <SendMoneyPage />, handle: { title: 'Send money' } },
      { path: 'payments/top-up', element: <AddFundsPage />, handle: { title: 'Add funds' } },
      { path: 'transactions', element: <TransactionsPage />, handle: { title: 'Transactions' } },
      { path: 'transactions/:transactionId', element: <TransactionDetailPage />, handle: { title: 'Transaction' } },
      {
        element: <AdminGuard />,
        children: [
          { path: 'admin/users', element: <AdminUsersPage />, handle: { title: 'Users' } },
          { path: 'admin/accounts', element: <AdminAccountsPage />, handle: { title: 'All accounts' } },
        ],
      },
      { path: '*', element: <NotFoundPage />, handle: { title: 'Not found' } },
    ],
  },
])
