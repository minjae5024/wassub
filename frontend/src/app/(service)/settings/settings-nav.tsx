"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";

const SETTINGS_NAV_ITEMS = [
  { href: "/settings/integrations", label: "연동 관리", index: "01" },
  { href: "/settings/dashboard", label: "대시보드 관리", index: "02" },
  { href: "/settings/notifications", label: "알림 설정", index: "03" },
  { href: "/settings/account", label: "계정 및 보안", index: "04" },
] as const;

export function SettingsNav() {
  const pathname = usePathname();

  return (
    <nav aria-label="설정 메뉴" className="border-2 border-black bg-[#f4f3ef] p-3">
      <p className="mb-3 hidden border-b-2 border-black px-2 pb-3 text-[11px] font-black uppercase tracking-[0.18em] text-[#77746b] md:block">
        Setting menu
      </p>
      <ul className="flex gap-2 overflow-x-auto pb-1 md:flex-col md:overflow-visible md:pb-0">
        {SETTINGS_NAV_ITEMS.map((item) => {
          const isCurrent = pathname === item.href;

          return (
            <li key={item.href} className="shrink-0">
              <Link
                href={item.href}
                aria-current={isCurrent ? "page" : undefined}
                className={`flex h-11 items-center gap-3 border-2 px-3 text-sm font-black transition-all focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#ff6b35] ${
                  isCurrent
                    ? "border-black bg-black text-white shadow-[4px_4px_0_#ff6b35]"
                    : "border-transparent bg-transparent text-[#333] hover:border-black hover:bg-white"
                }`}
              >
                <span
                  aria-hidden="true"
                  className={`text-[10px] ${isCurrent ? "text-[#ffcf33]" : "text-[#99958b]"}`}
                >
                  {item.index}
                </span>
                <span className="whitespace-nowrap">{item.label}</span>
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
