"use client";

import { usePathname } from "next/navigation";
import { useState, type ReactNode } from "react";
import { ServiceSidebar } from "./ServiceSidebar";

export function ServiceShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const isDashboard = pathname === "/dashboard";
  const [isCollapsed, setIsCollapsed] = useState(false);
  const [isMobileOpen, setIsMobileOpen] = useState(false);

  return (
    <div
      className={`bg-canvas text-content ${
        isDashboard ? "fixed inset-0" : "min-h-screen"
      }`}
    >
      <ServiceSidebar
        isCollapsed={isCollapsed}
        isMobileOpen={isMobileOpen}
        onCollapseToggle={() => setIsCollapsed((current) => !current)}
        onMobileToggle={() => setIsMobileOpen((current) => !current)}
        onNavigate={() => setIsMobileOpen(false)}
      />

      {isMobileOpen ? (
        <button
          type="button"
          aria-label="사이드바 닫기"
          onClick={() => setIsMobileOpen(false)}
          className="fixed inset-0 z-20 bg-overlay lg:hidden"
        />
      ) : null}

      <div
        aria-hidden="true"
        className={`pointer-events-none fixed inset-0 opacity-60 transition-[left] duration-200 [background-image:linear-gradient(var(--theme-grid)_1px,transparent_1px),linear-gradient(90deg,var(--theme-grid)_1px,transparent_1px)] [background-size:24px_24px] ${
          isCollapsed ? "lg:left-20" : "lg:left-64"
        }`}
      />
      <div
        className={`relative transition-[padding] duration-200 ${
          isDashboard ? "h-full" : "min-h-screen"
        } ${isCollapsed ? "lg:pl-20" : "lg:pl-64"}`}
      >
        <header className="flex h-16 items-center border-b-2 border-line bg-surface-subtle px-5 lg:hidden">
          <button
            type="button"
            aria-label="사이드바 열기"
            aria-expanded={isMobileOpen}
            onClick={() => setIsMobileOpen(true)}
            className="grid size-10 place-items-center border-2 border-line bg-surface shadow-[3px_3px_0_var(--theme-line)] transition-transform active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
          >
            <MenuIcon />
          </button>
          <span className="ml-4 font-mono text-sm font-black">WORKSPACE</span>
        </header>
        <div
          className={`mx-auto w-full max-w-7xl px-5 py-8 sm:px-8 lg:px-10 lg:py-10 ${
            isDashboard ? "h-[calc(100dvh-4rem)] lg:h-dvh" : ""
          }`}
        >
          {children}
        </div>
      </div>
    </div>
  );
}

function MenuIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="square"
      className="size-5"
    >
      <path d="M4 7h16M4 12h16M4 17h16" />
    </svg>
  );
}
