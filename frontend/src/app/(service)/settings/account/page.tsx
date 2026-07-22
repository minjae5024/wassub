import { ThemeSettings } from "@/features/settings/theme/ThemeSettings";

export default function AccountSettingsPage() {
  return (
    <div>
      <header className="border-b-2 border-line pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">
          Account &amp; Security
        </p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">계정 및 보안</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-content-muted">
          프로필과 로그인 및 보안 정보를 관리합니다.
        </p>
      </header>

      <ThemeSettings />

      <div className="mt-8 border-2 border-dashed border-line-subtle bg-canvas px-5 py-12 text-center">
        <span className="inline-grid size-10 place-items-center border-2 border-line bg-highlight text-lg font-black shadow-[3px_3px_0_var(--theme-line)]">
          +
        </span>
        <p className="mt-5 text-sm font-black">계정 설정 준비 중</p>
        <p className="mt-2 font-sans text-xs text-content-subtle">
          프로필과 로그인 보안 항목이 이곳에 표시됩니다.
        </p>
      </div>

      <section
        aria-labelledby="danger-zone-heading"
        className="mt-12 border-2 border-danger bg-danger-surface p-5 shadow-[5px_5px_0_var(--theme-danger)] sm:p-6"
      >
        <div className="flex items-center gap-3">
          <span aria-hidden="true" className="grid size-7 place-items-center bg-danger text-sm font-black text-on-strong">
            !
          </span>
          <h3 id="danger-zone-heading" className="text-lg font-black text-danger-content">
            위험 작업 영역
          </h3>
        </div>
        <p className="mt-3 font-sans text-sm leading-6 text-danger-muted">
          연동 초기화와 계정 삭제 등 되돌리기 어려운 작업을 관리합니다.
        </p>
      </section>
    </div>
  );
}
