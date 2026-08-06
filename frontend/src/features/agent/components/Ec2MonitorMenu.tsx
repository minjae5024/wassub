"use client";

import { useState } from "react";
import { Ec2MonitorModal } from "@/features/agent/components/Ec2MonitorModal";

/**
 * 헤더의 EC2 모니터링 진입 버튼.
 *
 * <p>워크스페이스 준비 여부로 버튼을 감추지 않는다 — 로딩·미연결 상태는
 * AgentMetricsPanel이 안내 문구로 처리하므로, 여기서 또 판단하면 버튼이 늦게
 * 나타났다 사라지는 것처럼 보인다.
 */
export function Ec2MonitorMenu() {
  const [isOpen, setIsOpen] = useState(false);

  return (
    <>
      <button
        type="button"
        onClick={() => setIsOpen(true)}
        aria-haspopup="dialog"
        aria-expanded={isOpen}
        className="flex h-9 items-center gap-1.5 border-2 border-line bg-highlight px-2.5 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
      >
        <ServerIcon />
        <span className="hidden sm:inline">EC2</span>
      </button>
      {isOpen ? <Ec2MonitorModal onClose={() => setIsOpen(false)} /> : null}
    </>
  );
}

function ServerIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="square"
      strokeLinejoin="miter"
      className="size-4 shrink-0"
    >
      <rect x="3" y="4" width="18" height="7" />
      <rect x="3" y="13" width="18" height="7" />
      <path d="M7 7.5h.01M7 16.5h.01" />
    </svg>
  );
}
