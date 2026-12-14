import { describe, expect, it } from 'vitest'
import { CreateAccountBody } from '../generated/account-zod/account-controller/account-controller.zod'
import { LoginBody, RegisterBody } from '../generated/auth-zod/auth-controller/auth-controller.zod'
import { CreatePaymentBody } from '../generated/payment-zod/payments/payments.zod'
import { TransferBody, VerifyOTPBody } from '../generated/transaction-zod/transaction-controller/transaction-controller.zod'

// Guards the Java Bean Validation rules surviving OpenAPI -> zod. If a DTO annotation change drops a rule,
// `npm run api:sync && npm run api:gen && npm test` goes red here.
const bad = (schema: { safeParse: (v: unknown) => { success: boolean } }, v: unknown) => expect(schema.safeParse(v).success).toBe(false)
const good = (schema: { safeParse: (v: unknown) => { success: boolean } }, v: unknown) => expect(schema.safeParse(v).success).toBe(true)

describe('auth', () => {
  it('login requires non-empty email and password', () => {
    bad(LoginBody, { email: '', password: 'x' })
    bad(LoginBody, { email: 'a@b.co', password: '' })
    bad(LoginBody, { email: 'a@b.co', password: 'x'.repeat(73) })
    good(LoginBody, { email: 'a@b.co', password: 'short' })
  })
  it('register enforces email format, password 10-72, name 2-100', () => {
    const ok = { email: 'a@b.co', password: 'longenough1', fullName: 'Ana' }
    good(RegisterBody, ok)
    bad(RegisterBody, { ...ok, email: '' })
    bad(RegisterBody, { ...ok, email: 'not-an-email' })
    bad(RegisterBody, { ...ok, password: '123456789' })
    bad(RegisterBody, { ...ok, fullName: 'A' })
  })
})

describe('accounts', () => {
  it('create account enforces name length, 10-digit phone, positive deposit', () => {
    const ok = { accountHolderName: 'Ana Popescu', email: 'a@b.co', phone: '0712345678', initialDeposit: 100, accountType: 'SAVING' }
    good(CreateAccountBody, ok)
    bad(CreateAccountBody, { ...ok, accountHolderName: 'Short' })
    bad(CreateAccountBody, { ...ok, phone: '071234567' })
    // right length, but not digits
    for (const phone of ['abcdefghij', '07123 4567', '+712345678', '0712-34567']) bad(CreateAccountBody, { ...ok, phone })
    bad(CreateAccountBody, { ...ok, initialDeposit: 0 })
    bad(CreateAccountBody, { ...ok, accountType: 'GOLD' })
  })
})

describe('transactions and payments', () => {
  it('transfer needs both accounts and a positive amount', () => {
    const ok = { senderAccountNumber: '1', receiverAccountNumber: '2', amount: 5 }
    good(TransferBody, ok)
    bad(TransferBody, { ...ok, senderAccountNumber: '' })
    bad(TransferBody, { ...ok, amount: -1 })
  })
  it('OTP must be exactly 6 digits (anchored)', () => {
    good(VerifyOTPBody, { otp: '123456' })
    bad(VerifyOTPBody, { otp: '12345' })
    bad(VerifyOTPBody, { otp: 'abc123456xyz' })
    bad(VerifyOTPBody, { otp: '1234567' })
  })
  it('payment needs an account and a positive amount', () => {
    bad(CreatePaymentBody, { accountNumber: '', amount: 10 })
    bad(CreatePaymentBody, { accountNumber: '1', amount: 0 })
  })
})
