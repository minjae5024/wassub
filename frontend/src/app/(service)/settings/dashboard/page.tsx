import { DashboardWidgetSettings } from "@/features/dashboard/components/DashboardWidgetSettings";

export default function DashboardSettingsPage() {
  return (
    <div>
      <header className="border-b-2 border-line pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">
          Dashboard
        </p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">대시보드 관리</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-content-muted">
          대시보드에 표시할 정보와 화면 구성을 관리합니다.
        </p>
      </header>
      <DashboardWidgetSettings />
    </div>
  );
}
