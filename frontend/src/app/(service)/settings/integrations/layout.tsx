import type { ReactNode } from "react";
import { IntegrationTabs } from "@/features/settings/integrations/IntegrationTabs";

export default function IntegrationsLayout({ children }: { children: ReactNode }) {
  return (
    <div>
      <header className="border-b-2 border-line pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">Integrations</p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">연동 설정</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-content-muted">서비스별 연결 상태와 워크스페이스 연동 범위를 관리합니다.</p>
      </header>
      <IntegrationTabs />
      {children}
    </div>
  );
}
