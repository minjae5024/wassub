"use client";

import type { ReactNode } from "react";
import { JiraDashboardProvider } from "@/features/jira/components/JiraDashboardProvider";
import { WorkspaceSseProvider } from "@/features/workspace/components/WorkspaceSseProvider";

export function DashboardProviders({ children }: { children: ReactNode }) {
  return (
    <WorkspaceSseProvider>
      <JiraDashboardProvider>{children}</JiraDashboardProvider>
    </WorkspaceSseProvider>
  );
}
