"use client";

import type { ReactNode } from "react";
import { JiraDashboardProvider } from "@/features/jira/components/JiraDashboardProvider";

// WorkspaceSseProvider는 (service) 레이아웃으로 올려 헤더까지 감싼다(연결 1개 유지). 여기선 대시보드
// 전용 컨텍스트만 둔다.
export function DashboardProviders({ children }: { children: ReactNode }) {
  return <JiraDashboardProvider>{children}</JiraDashboardProvider>;
}
