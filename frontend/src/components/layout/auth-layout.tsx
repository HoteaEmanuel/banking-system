import { BellRing, KeyRound, Landmark, ShieldCheck } from 'lucide-react'
import { Outlet } from 'react-router'

/** Split screen for sign in / register: brand panel on the left (hidden on small screens), form on the right. */
export function AuthLayout() {
  return (
    <div className="grid min-h-svh lg:grid-cols-2">
      <div className="relative hidden flex-col justify-between overflow-hidden bg-gradient-to-br from-[#1d3fa8] to-[#142b78] p-12 text-white lg:flex">
        <div className="flex items-center gap-2.5 text-lg font-semibold">
          <span className="grid size-9 place-items-center rounded-lg bg-white/15"><Landmark className="size-5" /></span> Banking
        </div>
        <div className="max-w-md">
          <div className="mb-8 w-72 -rotate-3 rounded-2xl bg-white/15 p-5 backdrop-blur">
            <p className="text-xs opacity-80">Current account</p>
            <p className="mt-1 text-3xl font-semibold tabular-nums">$4,820.35</p>
            <p className="mt-6 font-mono text-xs tracking-widest opacity-80">•••• •••• •••• 0401</p>
          </div>
          <p className="text-3xl leading-tight font-semibold tracking-tight">Move money with confidence.</p>
          <p className="mt-3 opacity-80">Every transfer is screened for fraud, and every unusual payment needs your one-time code.</p>
          <div className="mt-8 flex flex-wrap gap-x-5 gap-y-2 text-sm opacity-90">
            <span className="flex items-center gap-2"><ShieldCheck className="size-4" />Fraud screening</span>
            <span className="flex items-center gap-2"><KeyRound className="size-4" />One-time codes</span>
            <span className="flex items-center gap-2"><BellRing className="size-4" />Instant alerts</span>
          </div>
        </div>
        <p className="text-xs opacity-60">© Banking System</p>
      </div>
      <div className="flex items-center justify-center p-6">
        <div className="w-full max-w-sm"><Outlet /></div>
      </div>
    </div>
  )
}
