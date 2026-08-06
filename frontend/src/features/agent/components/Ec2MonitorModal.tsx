"use client";

import { useEffect, useRef } from "react";
import { createPortal } from "react-dom";
import { AgentMetricsPanel } from "@/features/agent/components/AgentMetricsPanel";

type Ec2MonitorModalProps = {
  onClose: () => void;
};

/**
 * 헤더에서 EC2 메트릭을 띄우는 모달.
 *
 * <p>AgentMetricsPanel은 열려 있는 동안 30초마다 다시 조회한다. 그래서 닫혀 있을
 * 때는 마운트하지 않는다 — 호출부가 조건부로 렌더해 폴링이 헤더에 상주하지 않게
 * 한다.
 */
export function Ec2MonitorModal({ onClose }: Ec2MonitorModalProps) {
  const dialogRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    dialogRef.current?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") onClose();
    }
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [onClose]);

  return createPortal(
    <div
      className="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-overlay p-4"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="ec2-monitor-modal-title"
        tabIndex={-1}
        className="w-full max-w-5xl border-2 border-line bg-canvas shadow-[8px_8px_0_var(--theme-highlight)] outline-none"
      >
        <header className="flex items-center justify-between gap-4 border-b-2 border-line bg-surface px-5 py-4">
          <div className="min-w-0">
            <p className="font-mono text-[10px] font-black uppercase tracking-[0.2em] text-accent">
              EC2 monitoring
            </p>
            <h2
              id="ec2-monitor-modal-title"
              className="font-mono text-lg font-black"
            >
              서버 리소스 모니터링
            </h2>
          </div>
          <button
            type="button"
            aria-label="EC2 모니터링 닫기"
            onClick={onClose}
            className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-lg font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ×
          </button>
        </header>

        <div className="max-h-[80vh] overflow-y-auto p-5">
          <AgentMetricsPanel />
        </div>
      </div>
    </div>,
    document.body,
  );
}
