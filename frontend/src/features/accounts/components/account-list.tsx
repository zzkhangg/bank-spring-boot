import { useQuery } from "@tanstack/react-query";
import { AlertCircle, ArrowUpRight, MoreHorizontal, WalletCards } from "lucide-react";
import { accountKeys, getMyAccounts } from "../api/accounts";

const money = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" });

export function AccountList() {
  const accounts = useQuery({ queryKey: accountKeys.mine, queryFn: getMyAccounts });

  if (accounts.isPending) return <div className="h-[290px] animate-pulse rounded-[22px] bg-muted" aria-label="Loading accounts" />;
  if (accounts.isError) {
    return (
      <div className="flex gap-3 rounded-lg border border-destructive/25 p-4 text-sm text-destructive" role="alert">
        <AlertCircle className="size-5 shrink-0" />
        Accounts could not be loaded. Check that the banking service is running, then refresh.
      </div>
    );
  }
  if (accounts.data.length === 0) {
    return <p className="rounded-lg border border-dashed p-8 text-center text-sm text-muted-foreground">No accounts are linked to this customer yet.</p>;
  }

  const totalBalance = accounts.data.reduce((total, account) => total + account.balance, 0);

  return (
    <section className="grid gap-5 xl:grid-cols-[minmax(0,1.35fr)_minmax(290px,.65fr)]" aria-label="Balance and accounts">
      <article className="balance-orbit relative isolate flex min-h-[270px] overflow-hidden rounded-[22px] bg-primary p-6 text-white shadow-[0_16px_35px_rgb(51_92_255_/_20%)] sm:p-7">
        <div className="relative z-[1] flex w-full flex-col">
          <div className="flex items-center justify-between">
            <p className="text-[10px] font-bold tracking-[0.14em] text-white/70">TOTAL BALANCE</p>
            <span className="grid size-8 place-items-center rounded-full border border-white/25"><MoreHorizontal className="size-4" /></span>
          </div>
          <p className="font-display number mt-5 text-4xl font-semibold tracking-[-0.055em] sm:text-5xl">{money.format(totalBalance)}</p>
          <p className="mt-3 text-xs text-white/65">Across {accounts.data.length} {accounts.data.length === 1 ? "account" : "accounts"}</p>
          <div className="mt-auto flex items-center justify-between border-t border-white/20 pt-5 text-xs text-white/70">
            <span>Available balances</span><span className="font-semibold text-white">Live overview</span>
          </div>
        </div>
        <div className="absolute right-10 top-24 hidden size-16 rotate-12 place-items-center rounded-2xl border border-white/40 bg-mint text-3xl font-bold text-foreground shadow-[7px_8px_0_rgb(23_27_53_/_15%)] sm:grid" aria-hidden>b<span className="text-coral">.</span></div>
      </article>

      <div className="min-w-0">
        <div className="mb-3 flex items-end justify-between">
          <div><p className="text-[10px] font-bold tracking-[0.13em] text-muted-foreground">YOUR ACCOUNTS</p><h2 className="font-display mt-1 text-xl font-semibold tracking-[-0.04em]">Accounts <span className="text-xs text-muted-foreground">{String(accounts.data.length).padStart(2, "0")}</span></h2></div>
          <WalletCards className="size-5 text-primary" aria-hidden />
        </div>
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-1">
          {accounts.data.map((account, index) => (
            <article key={account.accountId} className={`relative isolate min-h-[112px] overflow-hidden rounded-2xl p-4 ${index % 2 === 0 ? "bg-ink text-white" : "bg-lavender text-foreground"}`}>
              <div className="relative z-[1] flex items-start justify-between gap-3">
                <div>
                  <div className="flex items-center gap-2">
                    <h3 className="text-sm font-bold">Account •••• {account.accountNumber.slice(-4)}</h3>
                    <span className={`rounded-full px-2 py-0.5 text-[9px] font-bold ${index % 2 === 0 ? "bg-white/15 text-white/75" : "bg-white/70 text-primary"}`}>{account.status.toLowerCase()}</span>
                  </div>
                  <p className={`mt-2 text-[10px] tracking-[0.12em] ${index % 2 === 0 ? "text-white/55" : "text-muted-foreground"}`}>AVAILABLE BALANCE</p>
                </div>
                <span className="font-display text-lg font-bold opacity-75">bf</span>
              </div>
              <div className="relative z-[1] mt-4 flex items-end justify-between">
                <p className="font-display number text-xl font-semibold tracking-[-0.03em]">{money.format(account.balance)}</p>
                <ArrowUpRight className="size-4 opacity-60" aria-hidden />
              </div>
              <span className="absolute -right-8 -top-12 size-32 rotate-[28deg] rounded-[45%] border border-current opacity-10 shadow-[0_0_0_10px_currentColor,0_0_0_22px_currentColor]" aria-hidden />
            </article>
          ))}
        </div>
      </div>
    </section>
  );
}
