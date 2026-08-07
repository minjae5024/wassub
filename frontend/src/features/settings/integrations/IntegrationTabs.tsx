"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

const INTEGRATION_TABS = [
  { href: "/settings/integrations/jira", label: "Jira", index: "01" },
  { href: "/settings/integrations/notion", label: "Notion", index: "02" },
  { href: "/settings/integrations/jenkins", label: "Jenkins", index: "03" },
] as const;

export function IntegrationTabs() {
  const pathname = usePathname();
  return (
    <nav
      aria-label="연동 서비스"
      className="mt-6 overflow-x-auto border-2 border-line bg-surface-subtle p-2 shadow-[4px_4px_0_var(--theme-line)]"
    >
      <ul className="flex min-w-max gap-2">
        {INTEGRATION_TABS.map((tab) => {
          const isCurrent = pathname === tab.href;
          return (
            <li key={tab.href}>
              <Link
                href={tab.href}
                aria-current={isCurrent ? "page" : undefined}
                className={`flex min-w-28 items-center gap-3 border-2 px-4 py-3 text-sm font-black transition-[background-color,color,box-shadow,transform] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-bright ${
                  isCurrent
                    ? "-translate-y-0.5 border-line bg-line text-on-strong shadow-[3px_3px_0_var(--theme-accent-bright)]"
                    : "border-line-subtle bg-surface text-content-muted hover:border-line hover:bg-highlight hover:text-content"
                }`}
              >
                <span
                  aria-hidden="true"
                  className={`grid size-6 place-items-center border-2 text-[10px] ${
                    isCurrent
                      ? "border-on-strong bg-accent-bright text-line"
                      : "border-line-subtle bg-surface-subtle text-content-subtle"
                  }`}
                >
                  {tab.index}
                </span>
                <span>{tab.label}</span>
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
