import type { ReactNode } from "react";
import { ServiceShell } from "@/components/layout/ServiceShell";
import { ActiveWorkspaceProvider } from "@/features/workspace/components/ActiveWorkspaceProvider";

export default function ServiceLayout({ children }: { children: ReactNode }) {
  return (
    <ActiveWorkspaceProvider>
      <ServiceShell>{children}</ServiceShell>
    </ActiveWorkspaceProvider>
  );
}
