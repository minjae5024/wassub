import Link from "next/link";

export default function HomePage() {
  return (
    <main className="relative grid min-h-screen place-items-center overflow-hidden bg-canvas px-5 py-12 font-mono text-content">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 opacity-70 [background-image:linear-gradient(var(--theme-grid)_1px,transparent_1px),linear-gradient(90deg,var(--theme-grid)_1px,transparent_1px)] [background-size:24px_24px]"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -left-24 -top-24 size-80 rounded-full bg-glow/60 blur-3xl"
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -bottom-32 -right-24 size-96 rounded-full bg-accent-bright/15 blur-3xl"
      />

      <section className="relative z-10 flex w-full max-w-md flex-col items-center text-center">
        <div
          aria-hidden="true"
          className="mb-6 grid size-20 rotate-3 grid-cols-2 gap-1 border-2 border-line bg-surface p-2 shadow-[6px_6px_0_var(--theme-line)]"
        >
          <span className="bg-accent-bright" />
          <span className="bg-line" />
          <span className="bg-line" />
          <span className="bg-highlight" />
        </div>

        <h1 className="text-5xl font-black tracking-[-0.08em] sm:text-6xl">
          WASSUB
        </h1>
        <p className="mt-3 font-sans text-sm font-bold tracking-[0.08em] text-content-subtle">
          SSAFY 협업 도구 통합 대시보드
        </p>

        <blockquote className="mt-12 text-2xl font-black tracking-[-0.05em] sm:text-3xl">
          “힘들면 힘을내”
        </blockquote>

        <Link
          href="/login"
          className="mt-12 flex h-14 w-full items-center justify-center border-2 border-line bg-line px-6 text-base font-black text-on-strong shadow-[6px_6px_0_var(--theme-accent-bright)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent-bright active:translate-x-1 active:translate-y-1 active:shadow-none"
        >
          로그인
        </Link>

        <Link
          href="/signup"
          className="mt-8 font-sans text-sm text-content-muted underline decoration-accent-bright decoration-2 underline-offset-4 transition-colors hover:text-content focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent-bright"
        >
          아직 계정이 없으신가요?
        </Link>
      </section>
    </main>
  );
}
