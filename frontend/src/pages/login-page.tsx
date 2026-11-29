import { LoginForm } from "@/features/auth/components/login-form";
import { useSession } from "@/features/auth/model/use-session";
import { LockKeyhole, ShieldCheck } from "lucide-react";
import { Link, Navigate } from "react-router-dom";

export function LoginPage() {
  const tokens = useSession();
  if (tokens) return <Navigate to="/" replace />;
  return (
    <main className="grid min-h-screen lg:grid-cols-[minmax(0,1.15fr)_minmax(420px,0.85fr)]">
      <section className="relative hidden overflow-hidden bg-primary p-12 text-white lg:flex lg:flex-col lg:justify-between">
        <div className="statement-lines absolute inset-y-0 right-14 w-px opacity-30" aria-hidden />
        <div className="font-display flex items-center gap-3 text-2xl font-bold tracking-[-0.06em]"><span className="bankflow-mark" aria-hidden><span /><span /><span /></span>bankflow<span className="-ml-3 text-coral">.</span></div>
        <div className="relative max-w-xl pb-12">
          <p className="mb-8 text-sm text-white/60">Your money, in motion</p>
          <h1 className="font-display text-balance text-5xl font-semibold leading-[1.02] tracking-[-0.055em]">A brighter way to see what your money is doing.</h1>
          <p className="mt-6 max-w-md text-lg leading-8 text-white/70">Review your accounts in one clear space, connected directly to your secure banking profile.</p>
          <div className="mt-9 inline-flex items-center gap-3 rounded-2xl bg-mint px-4 py-3 text-sm text-foreground"><ShieldCheck className="size-5 text-primary" /> Secure session. Real account data.</div>
        </div>
        <p className="text-sm text-white/50">Private session · Encrypted connection</p>
      </section>
      <section className="flex items-center justify-center px-6 py-12 sm:px-12">
        <div className="w-full max-w-sm">
          <div className="font-display mb-10 flex items-center gap-3 text-xl font-bold tracking-[-0.05em] text-primary lg:hidden"><span className="bankflow-mark" aria-hidden><span /><span /><span /></span><span className="text-foreground">bankflow<span className="text-coral">.</span></span></div>
          <div className="mb-8">
            <div className="mb-5 grid size-11 place-items-center rounded-full bg-accent"><LockKeyhole className="size-5 text-accent-foreground" /></div>
            <h2 className="text-3xl font-semibold tracking-[-0.025em]">Welcome back</h2>
            <p className="mt-2 text-muted-foreground">Sign in with your customer credentials.</p>
          </div>
          <LoginForm />

          <p className="mt-6 text-center text-sm text-muted-foreground">New to BankFlow? <Link className="font-semibold text-primary underline-offset-4 hover:underline" to="/register">Create a profile</Link></p>
          
          <p className="mt-8 text-center text-xs leading-5 text-muted-foreground">Your session is kept in memory and clears when this tab closes or reloads.</p>
        </div>
      </section>
    </main>
  );
}
