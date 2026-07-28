"use client";

import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { ServiceHeader } from "./ServiceHeader";

export function ServiceShell({ children }: { children: ReactNode }) {
  const isDashboard = usePathname() === "/dashboard";

  return (
    <div
      className={`relative flex bg-canvas text-content ${
        isDashboard ? "h-dvh overflow-hidden" : "min-h-screen"
      }`}
    >
      <div
        aria-hidden="true"
        className="pointer-events-none fixed inset-0 opacity-60 [background-image:linear-gradient(var(--theme-grid)_1px,transparent_1px),linear-gradient(90deg,var(--theme-grid)_1px,transparent_1px)] [background-size:24px_24px]"
      />
      <div className="relative flex min-h-0 w-full flex-col">
        <ServiceHeader />
        <div
          className={`mx-auto w-full px-4 sm:px-6 lg:px-8 ${
            isDashboard
              ? "min-h-0 flex-1 overflow-hidden py-4"
              : "max-w-7xl py-8 lg:py-10"
          }`}
        >
          {children}
        </div>
      </div>
    </div>
  );
}
