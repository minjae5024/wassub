import type { ReactNode } from "react";
import { ServiceShell } from "@/components/layout/ServiceShell";

export default function ServiceLayout({ children }: { children: ReactNode }) {
  return <ServiceShell>{children}</ServiceShell>;
}
