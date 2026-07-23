"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";

type NavigationItem = {
  href: string;
  label: string;
  icon: ReactNode;
};

const navigationItems: NavigationItem[] = [
  // {
  //   href: "/",
  //   label: "홈",
  //   icon: (
  //     <path d="M3 10.5 12 3l9 7.5V21a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1V10.5Z" />
  //   ),
  // },
  {
    href: "/dashboard",
    label: "대시보드",
    icon: (
      <>
        <rect x="3" y="3" width="7" height="7" />
        <rect x="14" y="3" width="7" height="7" />
        <rect x="3" y="14" width="7" height="7" />
        <rect x="14" y="14" width="7" height="7" />
      </>
    ),
  },
  {
    href: "/guidelines",
    label: "팀 가이드",
    icon: (
      <>
        <path d="M4 4h6a3 3 0 0 1 3 3v13a3 3 0 0 0-3-3H4Z" />
        <path d="M20 4h-6a3 3 0 0 0-3 3v13a3 3 0 0 1 3-3h6Z" />
      </>
    ),
  },
  {
    href: "/settings",
    label: "설정",
    icon: (
      <>
        <circle cx="12" cy="12" r="3" />
        <path d="M19.4 15a1.7 1.7 0 0 0 .34 1.88l.06.06-2.83 2.83-.06-.06a1.7 1.7 0 0 0-1.88-.34 1.7 1.7 0 0 0-1.03 1.56V21h-4v-.08A1.7 1.7 0 0 0 8.94 19.4a1.7 1.7 0 0 0-1.88.34l-.06.06-2.83-2.83.06-.06A1.7 1.7 0 0 0 4.57 15 1.7 1.7 0 0 0 3 14H3v-4h.08A1.7 1.7 0 0 0 4.6 8.94a1.7 1.7 0 0 0-.34-1.88L4.2 7l2.83-2.83.06.06A1.7 1.7 0 0 0 9 4.57 1.7 1.7 0 0 0 10 3V3h4v.08A1.7 1.7 0 0 0 15.06 4.6a1.7 1.7 0 0 0 1.88-.34L17 4.2 19.83 7l-.06.06A1.7 1.7 0 0 0 19.43 9 1.7 1.7 0 0 0 21 10h.08v4H21a1.7 1.7 0 0 0-1.6 1Z" />
      </>
    ),
  },
];

type ServiceSidebarProps = {
  isCollapsed: boolean;
  isMobileOpen: boolean;
  onCollapseToggle: () => void;
  onMobileToggle: () => void;
  onNavigate: () => void;
};

export function ServiceSidebar({
  isCollapsed,
  isMobileOpen,
  onCollapseToggle,
  onMobileToggle,
  onNavigate,
}: ServiceSidebarProps) {
  const pathname = usePathname();

  return (
    <aside
      className={`fixed inset-y-0 left-0 z-30 flex w-64 flex-col border-r-2 border-line bg-surface-subtle transition-[width,transform] duration-200 ${
        isMobileOpen ? "translate-x-0" : "-translate-x-full"
      } ${isCollapsed ? "lg:w-20" : "lg:w-64"} lg:translate-x-0`}
    >
      <div
        className={`flex h-20 items-center border-b-2 border-line ${
          isCollapsed ? "justify-center px-3" : "justify-between px-5"
        }`}
      >
        <Link
          href="/dashboard"
          onClick={onNavigate}
          className="group flex items-center gap-3 overflow-hidden font-mono font-black tracking-[-0.06em]"
          aria-label="Syncly 홈"
        >
          <span className="grid size-8 grid-cols-2 gap-0.5 border-2 border-line bg-surface p-1 shadow-[3px_3px_0_var(--theme-line)] transition-transform group-hover:-translate-y-0.5">
            <span className="bg-accent-bright" />
            <span className="bg-line" />
            <span className="bg-line" />
            <span className="bg-highlight" />
          </span>
          <span className={isCollapsed ? "hidden" : "text-lg"}>SYNCLY</span>
        </Link>
        <button
          type="button"
          aria-label="사이드바 닫기"
          onClick={onMobileToggle}
          className="grid size-9 place-items-center border-2 border-line bg-highlight lg:hidden"
        >
          <CloseIcon />
        </button>
      </div>

      <nav
        aria-label="주요 메뉴"
        className={`flex-1 px-4 py-6 ${isCollapsed ? "lg:px-3" : ""}`}
      >
        <ul className="flex flex-col gap-2">
          {navigationItems.map((item) => {
            const isActive =
              item.href === "/"
                ? pathname === "/"
                : pathname.startsWith(item.href);

            return (
              <li key={item.href} className="lg:w-full">
                <Link
                  href={item.href}
                  onClick={onNavigate}
                  aria-current={isActive ? "page" : undefined}
                  title={isCollapsed ? item.label : undefined}
                  className={`flex h-11 items-center border-2 font-mono text-sm font-black transition-all ${
                    isCollapsed
                      ? "lg:justify-center lg:px-0"
                      : "gap-3 px-3"
                  } ${
                    isActive
                      ? "border-line bg-line text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)]"
                      : "border-transparent hover:border-line hover:bg-surface"
                  }`}
                >
                  <svg
                    aria-hidden="true"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2"
                    strokeLinecap="square"
                    strokeLinejoin="miter"
                    className="size-5 shrink-0"
                  >
                    {item.icon}
                  </svg>
                  <span className={isCollapsed ? "lg:hidden" : ""}>
                    {item.label}
                  </span>
                </Link>
              </li>
            );
          })}
        </ul>
      </nav>

      <div
        className={`m-4 mt-auto border-2 border-line bg-surface p-4 font-mono shadow-[4px_4px_0_var(--theme-line)] ${
          isCollapsed ? "lg:hidden" : ""
        }`}
      >
        <div className="mb-3 flex items-center justify-between">
          <span className="text-xs font-black">WORKSPACE</span>
          <span className="size-2.5 rounded-full bg-success" />
        </div>
        <p className="truncate text-sm font-black">SSAFY TEAM</p>
        <p className="mt-1 text-[11px] text-content-subtle">4 services connected</p>
      </div>

      <button
        type="button"
        aria-label={isCollapsed ? "사이드바 펼치기" : "사이드바 접기"}
        aria-expanded={!isCollapsed}
        onClick={onCollapseToggle}
        className="absolute -right-4 top-24 hidden size-8 place-items-center border-2 border-line bg-highlight shadow-[2px_2px_0_var(--theme-line)] transition-transform active:translate-x-0.5 active:translate-y-0.5 active:shadow-none lg:grid"
      >
        <ChevronIcon pointsLeft={!isCollapsed} />
      </button>
    </aside>
  );
}

function CloseIcon() {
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
      <path d="m6 6 12 12M18 6 6 18" />
    </svg>
  );
}

function ChevronIcon({ pointsLeft }: { pointsLeft: boolean }) {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="square"
      className="size-4"
    >
      <path d={pointsLeft ? "m14 7-5 5 5 5" : "m10 7 5 5-5 5"} />
    </svg>
  );
}
