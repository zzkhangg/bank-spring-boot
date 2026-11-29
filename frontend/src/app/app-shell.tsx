import { ArrowLeftRight, CalendarClock, CreditCard, Home, LogOut, Settings2, Wallet } from "lucide-react";
import { NavLink, Outlet, useNavigate } from "react-router-dom";
import { Button } from "@/components/ui/button";
import { logout } from "@/features/auth/api/auth";
import { session } from "@/features/auth/model/session";

export function AppShell() {
  const navigate = useNavigate();
  const signOut = async () => {
    const refreshToken = session.get()?.refreshToken;
    session.set(null);
    navigate("/login", { replace: true });
    if (refreshToken) await logout(refreshToken).catch(() => undefined);
  };

  return (
    <div className="min-h-screen bg-background text-foreground lg:pl-[246px]">
      <aside className="fixed inset-y-0 left-0 z-20 hidden w-[246px] flex-col bg-primary px-[18px] py-7 text-white lg:flex" aria-label="Main navigation">
        <NavLink to="/" className="font-display flex items-center gap-3 px-3 text-2xl font-bold tracking-[-0.06em]">
          <span className="bankflow-mark" aria-hidden><span /><span /><span /></span>
          <span>bankflow<span className="text-coral">.</span></span>
        </NavLink>

        <p className="mb-3 mt-14 px-3 text-[10px] font-bold tracking-[0.14em] text-white/55">YOUR MONEY, IN MOTION</p>
        <nav className="space-y-1" aria-label="Primary">
          <NavLink to="/" end className={({ isActive }) => `flex h-12 items-center gap-3 rounded-xl px-3 text-sm transition-colors ${isActive ? "bg-white font-bold text-foreground shadow-lg shadow-blue-950/10" : "text-white/75 hover:bg-white/10 hover:text-white"}`}>
            <Home className="size-[18px]" aria-hidden /> Dashboard
          </NavLink>
          {[
            ["Accounts", Wallet],
            ["Transfers", ArrowLeftRight],
            ["Transactions", CreditCard],
            ["Scheduled payments", CalendarClock],
          ].map(([label, Icon]) => (
            <span key={label as string} className="flex h-12 cursor-not-allowed items-center gap-3 rounded-xl px-3 text-sm text-white/45" title="Planned feature">
              <Icon className="size-[18px]" aria-hidden /> {label as string}
            </span>
          ))}
        </nav>

        <div className="mt-auto space-y-3">
          <div className="relative overflow-hidden rounded-2xl bg-mint p-4 text-foreground">
            <span className="grid size-8 place-items-center rounded-lg bg-white text-primary">✦</span>
            <p className="mt-3 text-xs leading-5">A clear view today.<br /><strong>Better moves tomorrow.</strong></p>
            <span className="font-display absolute -bottom-4 right-2 rotate-[-12deg] text-6xl font-bold text-primary/20" aria-hidden>↗</span>
          </div>
          <span className="flex h-11 items-center gap-3 px-3 text-sm text-white/60"><Settings2 className="size-[18px]" /> Settings</span>
          <button className="flex w-full items-center gap-3 border-t border-white/15 px-3 pt-4 text-left text-sm text-white" onClick={signOut}>
            <span className="grid size-9 place-items-center rounded-full border-2 border-white/60 bg-coral font-bold text-foreground">MB</span>
            <span><strong className="block text-xs">Your profile</strong><small className="text-white/60">Secure session</small></span>
            <LogOut className="ml-auto size-4 text-white/70" aria-hidden />
          </button>
        </div>
      </aside>

      <header className="sticky top-0 z-10 border-b border-border bg-background/95 backdrop-blur">
        <div className="flex h-[68px] items-center justify-between px-5 lg:h-[78px] lg:px-10 xl:px-16">
          <NavLink to="/" className="font-display flex items-center gap-3 text-xl font-bold tracking-[-0.05em] text-primary lg:hidden">
            <span className="bankflow-mark" aria-hidden><span /><span /><span /></span>
            <span className="text-foreground">bankflow<span className="text-coral">.</span></span>
          </NavLink>
          <div className="hidden items-center gap-2 text-xs text-muted-foreground lg:flex"><span>My space</span><span className="text-border">/</span><strong className="text-foreground">Dashboard</strong></div>
          <Button variant="ghost" size="sm" onClick={signOut}><LogOut className="size-4" /> <span>Sign out</span></Button>
        </div>
      </header>

      <div className="pb-20 lg:pb-0">
        <Outlet />
      </div>

      <nav className="fixed inset-x-0 bottom-0 z-20 grid grid-cols-4 border-t border-border bg-white px-2 py-2 shadow-[0_-8px_30px_rgb(23_27_53_/_8%)] lg:hidden" aria-label="Mobile navigation">
        <NavLink to="/" className="flex flex-col items-center gap-1 rounded-lg py-1.5 text-[10px] font-semibold text-primary"><Home className="size-5" />Home</NavLink>
        <span className="flex flex-col items-center gap-1 py-1.5 text-[10px] text-muted-foreground/55"><Wallet className="size-5" />Accounts</span>
        <span className="flex flex-col items-center gap-1 py-1.5 text-[10px] text-muted-foreground/55"><ArrowLeftRight className="size-5" />Transfer</span>
        <span className="flex flex-col items-center gap-1 py-1.5 text-[10px] text-muted-foreground/55"><CreditCard className="size-5" />Activity</span>
      </nav>
    </div>
  );
}
