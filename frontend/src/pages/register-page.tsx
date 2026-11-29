import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { createCustomer } from "@/features/customers/api/customers";
import type { CreateCustomerRequest } from "@/features/customers/model/type";
import { getApiErrorMessage } from "@/lib/api/client";
import {
  ArrowLeft,
  CheckCircle2,
  LoaderCircle,
  LockKeyhole,
  MapPin,
  ShieldCheck,
  UserRound,
} from "lucide-react";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Link } from "react-router-dom";

interface SubmissionMessage {
  type: "success" | "error";
  text: string;
}

export const RegisterPage = () => {
  const [message, setMessage] = useState<SubmissionMessage | null>(null);

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<CreateCustomerRequest>({
    defaultValues: {
      firstName: "",
      lastName: "",
      email: "",
      phoneNumber: "",
      birthDate: "",
      password: "",
      address: { street: "", city: "", postalCode: "", country: "" },
    },
  });

  async function onSubmit(data: CreateCustomerRequest) {
    setMessage(null);

    try {
      await createCustomer(data);
      reset();
      setMessage({
        type: "success",
        text: "Your customer profile is ready. You can now sign in.",
      });
    } catch (error) {
      setMessage({
        type: "error",
        text: getApiErrorMessage(error, "We couldn't create your profile. Check your details and try again."),
      });
    }
  }

  return (
    <main className="register-page min-h-screen bg-background text-foreground">
      <header className="register-header sticky top-0 z-20 border-b border-border bg-background/90 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-5 lg:px-8">
          <Link to="/login" className="flex items-center gap-3 font-semibold">
            <span className="bankflow-mark text-primary" aria-hidden><span /><span /><span /></span>
            <span className="font-display text-xl font-bold tracking-[-0.05em]">bankflow<span className="text-coral">.</span></span>
          </Link>
          <Button variant="ghost" size="sm" asChild>
            <Link to="/login"><ArrowLeft className="size-4" aria-hidden /> Back to sign in</Link>
          </Button>
        </div>
      </header>

      <div className="relative mx-auto grid max-w-7xl gap-8 px-5 py-8 lg:grid-cols-[340px_minmax(0,760px)] lg:justify-between lg:px-8 lg:py-12">
        <aside className="lg:sticky lg:top-28 lg:self-start">
          <div className="register-hero relative overflow-hidden rounded-[28px] bg-primary p-7 text-white sm:p-9">
            <span className="register-hero-orbit" aria-hidden />
            <div className="relative z-[1]">
              <span className="mb-8 grid size-12 place-items-center rounded-2xl border border-white/25 bg-white/15 backdrop-blur">
                <ShieldCheck className="size-6" aria-hidden />
              </span>
              <p className="text-sm font-semibold text-white/65">Open your profile</p>
              <h1 className="font-display mt-3 text-4xl font-semibold leading-[1.04] tracking-[-0.055em]">
              A secure start to everyday banking.
              </h1>
              <p className="mt-5 max-w-[30rem] text-sm leading-6 text-white/70">
                Tell us who you are and where you live. Your details go directly to the secure banking service.
              </p>
              <div className="mt-9 flex items-center gap-3 border-t border-white/20 pt-6 text-xs text-white/65">
                <LockKeyhole className="size-4 shrink-0 text-mint" aria-hidden />
                Your password is never shown back to you.
              </div>
            </div>
          </div>

          <ol className="register-progress mt-8 hidden text-sm lg:block" aria-label="Registration sections">
            <li><span>1</span><div><strong>Personal details</strong><small>Identity and contact</small></div></li>
            <li><span>2</span><div><strong>Home address</strong><small>Where you currently live</small></div></li>
            <li><span>3</span><div><strong>Secure access</strong><small>Your sign-in password</small></div></li>
          </ol>

          <div className="mt-8 hidden gap-3 rounded-2xl bg-lavender p-4 text-sm text-muted-foreground lg:flex">
            <ShieldCheck className="mt-0.5 size-5 shrink-0 text-primary" aria-hidden />
            <p className="leading-6">Use information that matches your official records. Never reuse a banking password elsewhere.</p>
          </div>
        </aside>

        <section className="register-form-panel rounded-[28px] border border-border bg-card p-5 sm:p-8 lg:p-10" aria-labelledby="registration-form-heading">
          <div className="mb-9 flex items-start justify-between gap-6 border-b border-border pb-7">
            <div>
              <p className="mb-2 text-xs font-semibold text-primary">Customer application</p>
              <h2 id="registration-form-heading" className="font-display text-3xl font-semibold tracking-[-0.045em] sm:text-4xl">Create your profile</h2>
              <p className="mt-3 text-sm leading-6 text-muted-foreground">All fields are required. You will sign in after registration.</p>
            </div>
            <span className="hidden rounded-full bg-mint px-3 py-1.5 text-xs font-semibold text-accent-foreground sm:inline-flex">About 2 min</span>
          </div>

          <form className="space-y-9" onSubmit={handleSubmit(onSubmit)} noValidate>
            <fieldset className="space-y-5">
              <legend className="mb-6 flex items-center gap-4">
                <span className="register-step-icon bg-lavender text-primary"><UserRound className="size-5" aria-hidden /></span>
                <span><strong className="block text-lg">Personal details</strong><small className="mt-1 block text-sm font-normal text-muted-foreground">Your legal name and contact information</small></span>
              </legend>

              <div className="grid gap-5 sm:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="firstName">First name</Label>
                  <Input className="register-input" id="firstName" autoComplete="given-name" placeholder="e.g. Alex" aria-invalid={!!errors.firstName} {...register("firstName", { required: "First name is required" })} />
                  {errors.firstName && <p className="text-sm text-destructive">{errors.firstName.message}</p>}
                </div>
                <div className="space-y-2">
                  <Label htmlFor="lastName">Last name</Label>
                  <Input className="register-input" id="lastName" autoComplete="family-name" placeholder="e.g. Nguyen" aria-invalid={!!errors.lastName} {...register("lastName", { required: "Last name is required" })} />
                  {errors.lastName && <p className="text-sm text-destructive">{errors.lastName.message}</p>}
                </div>
              </div>

              <div className="grid gap-5 sm:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="birthDate">Date of birth</Label>
                  <Input className="register-input" id="birthDate" type="date" autoComplete="bday" aria-invalid={!!errors.birthDate} {...register("birthDate", { required: "Birth date is required" })} />
                  {errors.birthDate && <p className="text-sm text-destructive">{errors.birthDate.message}</p>}
                </div>
                <div className="space-y-2">
                  <Label htmlFor="phoneNumber">Phone number</Label>
                  <Input className="register-input" id="phoneNumber" inputMode="numeric" autoComplete="tel" placeholder="10 digits" aria-invalid={!!errors.phoneNumber} {...register("phoneNumber", {
                    required: "Phone number is required",
                    pattern: { value: /^\d{10}$/, message: "Phone number must contain exactly 10 digits" },
                  })} />
                  {errors.phoneNumber && <p className="text-sm text-destructive">{errors.phoneNumber.message}</p>}
                </div>
              </div>

              <div className="space-y-2">
                <Label htmlFor="email">Email address</Label>
                <Input className="register-input" id="email" type="email" autoComplete="email" placeholder="you@example.com" aria-invalid={!!errors.email} {...register("email", {
                  required: "Email is required",
                  pattern: { value: /^\S+@\S+\.\S+$/, message: "Enter a valid email address" },
                })} />
                {errors.email && <p className="text-sm text-destructive">{errors.email.message}</p>}
              </div>
            </fieldset>

            <fieldset className="space-y-5 border-t border-border pt-8">
              <legend className="mb-6 flex translate-y-4 items-center gap-4 bg-card pr-4">
                <span className="register-step-icon bg-mint text-accent-foreground"><MapPin className="size-5" aria-hidden /></span>
                <span><strong className="block text-lg">Home address</strong><small className="mt-1 block text-sm font-normal text-muted-foreground">Use your current residential address</small></span>
              </legend>
              <div className="space-y-2 pt-5">
                <Label htmlFor="street">Street address</Label>
                <Input className="register-input" id="street" autoComplete="street-address" placeholder="Street and house number" aria-invalid={!!errors.address?.street} {...register("address.street", { required: "Street is required" })} />
                {errors.address?.street && <p className="text-sm text-destructive">{errors.address.street.message}</p>}
              </div>
              <div className="grid gap-5 sm:grid-cols-2">
                <div className="space-y-2">
                  <Label htmlFor="city">City</Label>
                  <Input className="register-input" id="city" autoComplete="address-level2" placeholder="City" aria-invalid={!!errors.address?.city} {...register("address.city", { required: "City is required" })} />
                  {errors.address?.city && <p className="text-sm text-destructive">{errors.address.city.message}</p>}
                </div>
                <div className="space-y-2">
                  <Label htmlFor="postalCode">Postal code</Label>
                  <Input className="register-input" id="postalCode" autoComplete="postal-code" placeholder="Postal code" aria-invalid={!!errors.address?.postalCode} {...register("address.postalCode", {
                    required: "Postal code is required",
                    minLength: { value: 2, message: "Postal code must contain at least 2 characters" },
                    maxLength: { value: 12, message: "Postal code cannot exceed 12 characters" },
                  })} />
                  {errors.address?.postalCode && <p className="text-sm text-destructive">{errors.address.postalCode.message}</p>}
                </div>
              </div>
              <div className="space-y-2">
                <Label htmlFor="country">Country</Label>
                <Input className="register-input" id="country" autoComplete="country-name" placeholder="Country" aria-invalid={!!errors.address?.country} {...register("address.country", { required: "Country is required" })} />
                {errors.address?.country && <p className="text-sm text-destructive">{errors.address.country.message}</p>}
              </div>
            </fieldset>

            <fieldset className="space-y-5 border-t border-border pt-8">
              <legend className="mb-6 flex translate-y-4 items-center gap-4 bg-card pr-4">
                <span className="register-step-icon bg-[#ffe5de] text-coral"><LockKeyhole className="size-5" aria-hidden /></span>
                <span><strong className="block text-lg">Secure access</strong><small className="mt-1 block text-sm font-normal text-muted-foreground">Choose a password only you know</small></span>
              </legend>
              <div className="space-y-2 pt-5">
                <div className="flex items-center justify-between gap-4">
                  <Label htmlFor="password">Password</Label>
                  <span className="text-xs text-muted-foreground">8–30 characters</span>
                </div>
                <Input className="register-input" id="password" type="password" autoComplete="new-password" placeholder="Create a strong password" aria-invalid={!!errors.password} {...register("password", {
                  required: "Password is required",
                  minLength: { value: 8, message: "Password must contain at least 8 characters" },
                  maxLength: { value: 30, message: "Password cannot exceed 30 characters" },
                })} />
                {errors.password && <p className="text-sm text-destructive">{errors.password.message}</p>}
              </div>
            </fieldset>

            {message && (
              <div
                role={message.type === "error" ? "alert" : "status"}
                className={message.type === "success"
                  ? "flex gap-3 rounded-2xl border border-primary/20 bg-accent p-4 text-sm text-accent-foreground"
                  : "rounded-2xl border border-destructive/30 bg-destructive/5 p-4 text-sm text-destructive"}
              >
                {message.type === "success" && <CheckCircle2 className="size-5 shrink-0" aria-hidden />}
                <div>
                  <p>{message.text}</p>
                  {message.type === "success" && <Link to="/login" className="mt-2 inline-block font-semibold underline underline-offset-4">Continue to sign in</Link>}
                </div>
              </div>
            )}

            <div className="flex flex-col-reverse gap-4 border-t border-border pt-7 sm:flex-row sm:items-center sm:justify-between">
              <p className="text-sm text-muted-foreground">Already registered? <Link to="/login" className="font-semibold text-foreground underline underline-offset-4">Sign in</Link></p>
              <Button type="submit" className="register-submit h-12 rounded-xl px-6 sm:min-w-56" disabled={isSubmitting}>
                {isSubmitting && <LoaderCircle className="size-4 animate-spin" aria-hidden />}
                {isSubmitting ? "Creating profile…" : "Create customer profile"}
              </Button>
            </div>
          </form>
        </section>
      </div>
    </main>
  );
};
