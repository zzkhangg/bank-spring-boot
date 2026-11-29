import { ArrowDownLeft, ArrowRightLeft, ArrowUpRight, CalendarClock } from "lucide-react";
import { AccountList } from "@/features/accounts/components/account-list";

export function DashboardPage() {
  const today = new Intl.DateTimeFormat("en-US", {
    weekday: "long",
    day: "numeric",
    month: "long",
  }).format(new Date());

  return (
    <main className="mx-auto max-w-[1320px] px-5 py-8 lg:px-10 lg:py-9 xl:px-16">
      <section className="mb-8 flex flex-col justify-between gap-5 sm:flex-row sm:items-end" aria-labelledby="dashboard-title">
        <div>
          <p className="flex items-center gap-2 text-[11px] font-bold tracking-[0.12em] text-muted-foreground"><span className="size-1.5 rounded-full bg-mint ring-4 ring-mint/20" />{today.toUpperCase()}</p>
          <h1 id="dashboard-title" className="font-display mt-3 text-4xl font-semibold leading-none tracking-[-0.055em] sm:text-5xl">Your money,<br /><span className="text-primary">moving clearly.</span></h1>
        </div>
        <p className="max-w-xs rounded-2xl bg-lavender px-4 py-3 text-xs leading-5 text-muted-foreground"><strong className="text-foreground">Your live overview.</strong> Balances below come directly from your banking accounts.</p>
      </section>

      <AccountList />

      <section className="mt-9" aria-labelledby="actions-heading">
        <div className="mb-4 flex items-end justify-between">
          <div><p className="text-[10px] font-bold tracking-[0.13em] text-muted-foreground">MAKE A MOVE</p><h2 id="actions-heading" className="font-display mt-1 text-2xl font-semibold tracking-[-0.04em]">Quick actions</h2></div>
          <p className="text-xs text-muted-foreground">Flows coming next</p>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          {[
            ["Transfer", "Send money", ArrowRightLeft, "bg-primary text-white"],
            ["Deposit", "Add funds", ArrowDownLeft, "bg-mint text-foreground"],
            ["Withdraw", "Take out funds", ArrowUpRight, "bg-[#ffe5de] text-foreground"],
            ["Schedule", "Plan ahead", CalendarClock, "bg-lavender text-foreground"],
          ].map(([label, detail, Icon, tone]) => (
            <button key={label as string} type="button" disabled className={`flex items-center gap-3 rounded-2xl p-4 text-left opacity-70 ${tone as string}`}>
              <span className="grid size-10 place-items-center rounded-xl bg-white/80 text-primary"><Icon className="size-5" aria-hidden /></span>
              <span><strong className="block text-sm">{label as string}</strong><small className="opacity-65">{detail as string}</small></span>
              <span className="ml-auto text-xs opacity-60">Soon</span>
            </button>
          ))}
        </div>
      </section>
    </main>
  );
}
