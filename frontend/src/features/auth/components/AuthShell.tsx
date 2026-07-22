import Link from "next/link";
import type { ReactNode } from "react";

type AuthShellProps = {
  children: ReactNode;
  eyebrow: string;
  title: string;
  description: string;
  step: string;
};

export function AuthShell({
  children,
  eyebrow,
  title,
  description,
  step,
}: AuthShellProps) {
  return (
    <main className="relative min-h-screen overflow-hidden bg-canvas px-5 py-6 font-mono text-content sm:px-8 lg:px-12">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 opacity-70 [background-image:linear-gradient(var(--theme-grid)_1px,transparent_1px),linear-gradient(90deg,var(--theme-grid)_1px,transparent_1px)] [background-size:24px_24px]"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -left-20 -top-20 h-72 w-72 rounded-full bg-glow/55 blur-2xl"
      />

      <header className="relative z-10 mx-auto flex max-w-6xl items-center justify-between border-b-2 border-line pb-4">
        <Link
          href="/"
          className="group flex items-center gap-3 font-black tracking-[-0.06em]"
          aria-label="Syncly 홈"
        >
          <span className="grid size-9 grid-cols-2 gap-0.5 border-2 border-line bg-surface p-1 shadow-[3px_3px_0_var(--theme-line)] transition-transform group-hover:-translate-y-0.5">
            <span className="bg-accent-bright" />
            <span className="bg-line" />
            <span className="bg-line" />
            <span className="bg-highlight" />
          </span>
          <span className="text-xl">SYNCLY</span>
        </Link>
        <span className="border-2 border-accent-bright bg-canvas px-3 py-1 text-xs font-bold text-accent">
          {step}
        </span>
      </header>

      <div className="relative z-10 mx-auto grid min-h-[calc(100vh-86px)] max-w-6xl items-center gap-12 py-12 lg:grid-cols-[1fr_460px]">
        <section className="max-w-xl">
          <p className="mb-5 flex items-center gap-3 text-xs font-bold uppercase tracking-[0.2em] text-accent">
            <span className="h-0.5 w-8 bg-accent-bright" />
            {eyebrow}
          </p>
          <h1 className="text-4xl font-black leading-[1.05] tracking-[-0.07em] sm:text-6xl">
            {title}
          </h1>
          <p className="mt-6 max-w-lg font-sans text-base leading-7 text-content-muted sm:text-lg">
            {description}
          </p>
          <div className="mt-10 hidden items-center gap-3 text-sm font-bold lg:flex">
            <span className="grid size-8 place-items-center border-2 border-line bg-highlight">
              +
            </span>
            Jira · GitLab · Notion · Mattermost
          </div>
        </section>

        <section className="border-2 border-line bg-surface shadow-[8px_8px_0_var(--theme-line)]">
          <div className="flex items-center justify-between border-b-2 border-line bg-surface-subtle px-5 py-4">
            <div className="flex gap-2" aria-hidden="true">
              <span className="size-2.5 rounded-full bg-accent-bright" />
              <span className="size-2.5 rounded-full bg-highlight" />
              <span className="size-2.5 rounded-full bg-line" />
            </div>
            <span className="text-xs font-bold uppercase tracking-wider">
              Secure access
            </span>
          </div>
          <div className="p-6 sm:p-8">{children}</div>
        </section>
      </div>
    </main>
  );
}

type AuthFieldProps = {
  id: string;
  label: string;
  type?: "email" | "password" | "text";
  placeholder: string;
  autoComplete: string;
  hint?: string;
};

export function AuthField({
  id,
  label,
  type = "text",
  placeholder,
  autoComplete,
  hint,
}: AuthFieldProps) {
  return (
    <div>
      <label htmlFor={id} className="mb-2 block text-sm font-black">
        {label}
      </label>
      <input
        id={id}
        name={id}
        type={type}
        placeholder={placeholder}
        autoComplete={autoComplete}
        aria-describedby={hint ? `${id}-hint` : undefined}
        required
        className="h-12 w-full border-2 border-line bg-canvas px-4 font-sans text-sm outline-none transition-shadow placeholder:text-content-placeholder focus:shadow-[4px_4px_0_var(--theme-accent-bright)]"
      />
      {hint ? (
        <p id={`${id}-hint`} className="mt-2 font-sans text-xs text-content-subtle">
          {hint}
        </p>
      ) : null}
    </div>
  );
}

export const submitButtonClassName =
  "h-12 w-full border-2 border-line bg-line px-5 text-sm font-black text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent-bright active:translate-x-1 active:translate-y-1 active:shadow-none";
