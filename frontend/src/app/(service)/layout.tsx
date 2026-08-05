import type { ReactNode } from "react";
import { ServiceShell } from "@/components/layout/ServiceShell";
import { ActiveWorkspaceProvider } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { WorkspaceSseProvider } from "@/features/workspace/components/WorkspaceSseProvider";

export default function ServiceLayout({ children }: { children: ReactNode }) {
  // Why: SSE 구독을 서비스 영역 전체(헤더 포함)로 올린다. 헤더의 투표 UI가 실시간 이벤트를 받으려면
  // WorkspaceSseProvider가 헤더의 조상이어야 한다. 연결은 하나만 유지되도록 대시보드에서는 제거했다.
  return (
    <ActiveWorkspaceProvider>
      <WorkspaceSseProvider>
        <ServiceShell>{children}</ServiceShell>
      </WorkspaceSseProvider>
    </ActiveWorkspaceProvider>
  );
}
