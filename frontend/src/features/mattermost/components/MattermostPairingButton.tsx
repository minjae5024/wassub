"use client";

import { useEffect, useState } from "react";
import { MattermostPairingCode } from "@/features/mattermost/components/MattermostPairingCode";

const DEFAULT_TRIGGER_CLASS =
  "border-2 border-line bg-surface px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5";

/**
 * "Mattermost 연동 안내" 버튼 + 페어링 코드 발급 모달.
 * 벨의 최근 공지 패널 등에서 공유한다.
 */
export function MattermostPairingButton({
  className,
  label = "Mattermost 연동 안내",
}: {
  className?: string;
  label?: string;
}) {
  const [open, setOpen] = useState(false);

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className={className ?? DEFAULT_TRIGGER_CLASS}
      >
        {label}
      </button>
      {open ? <MattermostPairingModal onClose={() => setOpen(false)} /> : null}
    </>
  );
}

function MattermostPairingModal({ onClose }: { onClose: () => void }) {
  useEffect(() => {
    // capture + stopPropagation: 이 모달은 벨 드롭다운 위에 뜬다. Escape로 드롭다운까지 함께
    // 닫히지 않도록 전파를 끊는다(JenkinsAiConsentModal과 동일 패턴).
    const close = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.stopPropagation();
      onClose();
    };
    document.addEventListener("keydown", close, true);
    return () => document.removeEventListener("keydown", close, true);
  }, [onClose]);

  return (
    <div
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      className="fixed inset-0 z-[80] grid place-items-center overflow-y-auto bg-overlay p-4"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-label="Mattermost 연동 안내"
        className="max-h-[85vh] w-full max-w-md overflow-y-auto border-2 border-line bg-canvas p-6 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <div className="mb-2 flex justify-end">
          <button
            type="button"
            aria-label="닫기"
            onClick={onClose}
            className="grid size-7 place-items-center border-2 border-line bg-surface font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ✕
          </button>
        </div>
        <MattermostPairingCode />
      </section>
    </div>
  );
}
