import type { ReactNode } from "react";

import { SettingsNav } from "./settings-nav";

type SettingsLayoutProps = Readonly<{
  children: ReactNode;
}>;

export default function SettingsLayout({ children }: SettingsLayoutProps) {
  return (
    <main className="mx-auto w-full max-w-6xl font-mono">
      <header className="relative border-b-2 border-black pb-7">
        <div
          aria-hidden="true"
          className="absolute right-0 top-0 hidden size-14 rotate-3 grid-cols-2 gap-1 border-2 border-black bg-white p-2 shadow-[4px_4px_0_#111] sm:grid"
        >
          <span className="bg-[#ff6b35]" />
          <span className="bg-black" />
          <span className="bg-black" />
          <span className="bg-[#ffcf33]" />
        </div>
        <p className="text-xs font-black uppercase tracking-[0.2em] text-[#d84a18]">
          Settings / 03
        </p>
        <h1 className="mt-3 text-4xl font-black tracking-[-0.06em] sm:text-5xl">
          설정
        </h1>
        <p className="mt-3 max-w-2xl font-sans text-sm leading-6 text-[#6b6b63]">
          서비스 연동과 대시보드, 알림 및 계정 설정을 관리합니다.
        </p>
      </header>

      <div className="mt-8 grid items-start gap-7 md:grid-cols-[14rem_minmax(0,1fr)] lg:gap-10">
        <SettingsNav />

        <section className="min-w-0 border-2 border-black bg-white p-6 shadow-[8px_8px_0_#111] sm:p-8">
          {children}
        </section>
      </div>
    </main>
  );
}
