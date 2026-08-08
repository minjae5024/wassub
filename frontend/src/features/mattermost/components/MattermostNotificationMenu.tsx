"use client";

import { useEffect, useRef, useState } from "react";
import { NoticeList } from "@/features/mattermost/components/NoticeList";

const BELL_PREVIEW_LIMIT = 6;

export function MattermostNotificationMenu() {
  const [isOpen, setIsOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isOpen) return;

    const closeOnOutsideClick = (event: PointerEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") setIsOpen(false);
    };

    document.addEventListener("pointerdown", closeOnOutsideClick);
    document.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("pointerdown", closeOnOutsideClick);
      document.removeEventListener("keydown", closeOnEscape);
    };
  }, [isOpen]);

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        aria-label="공지 알림 열기"
        aria-expanded={isOpen}
        aria-controls="mattermost-notification-panel"
        onClick={() => setIsOpen((current) => !current)}
        className="relative grid size-9 place-items-center border-2 border-line bg-surface shadow-[2px_2px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      >
        <BellIcon />
      </button>

      {isOpen ? (
        <section
          id="mattermost-notification-panel"
          aria-label="새 공지 알림"
          className="fixed inset-x-4 top-16 z-50 border-2 border-line bg-surface shadow-[6px_6px_0_var(--theme-line)] sm:absolute sm:inset-x-auto sm:right-0 sm:top-full sm:mt-3 sm:w-[25rem]"
        >
          <div className="border-b-2 border-line bg-highlight p-4">
            <p className="font-mono text-[10px] font-black tracking-[0.16em] text-content-muted">
              MATTERMOST NOTICE
            </p>
            <h2 className="mt-1 text-lg font-black">최근 공지</h2>
            <p className="mt-1 text-xs font-bold text-content-muted">
              전체공지와 내 반 공지를 최신순으로 보여줍니다.
            </p>
          </div>

          <div className="max-h-[min(30rem,calc(100dvh-9rem))] overflow-y-auto">
            <NoticeList limit={BELL_PREVIEW_LIMIT} />
          </div>
        </section>
      ) : null}
    </div>
  );
}

function BellIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4"
    >
      <path d="M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9" />
      <path d="M10 21h4" />
    </svg>
  );
}
