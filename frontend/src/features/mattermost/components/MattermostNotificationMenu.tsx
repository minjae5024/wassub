"use client";

import { useEffect, useRef, useState } from "react";
import { MattermostPairingButton } from "@/features/mattermost/components/MattermostPairingButton";
import { NoticeListView } from "@/features/mattermost/components/NoticeList";
import {
  getLastSeenNoticeId,
  setLastSeenNoticeId,
} from "@/features/mattermost/config/notice-read-state";
import { useNotices } from "@/features/mattermost/hooks/use-notices";

const BELL_PREVIEW_LIMIT = 6;

export function MattermostNotificationMenu() {
  const [isOpen, setIsOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);

  // 헤더에 항상 마운트되므로 여기서 조회하면 드롭다운이 닫혀 있어도 SSE로 배지가 실시간 갱신된다.
  // 이 한 번의 조회를 배지 계산과 드롭다운 목록(NoticeListView)이 공유한다.
  const data = useNotices();
  const { status, notices } = data;

  // "안 읽음": lastSeen보다 큰 id의 공지 수. 최초 방문(lastSeen 없음)은 첫 ready 렌더에서 현재
  // 최대 id를 기준선으로 스냅샷해(렌더 중 조건부 setState — React 공식 "렌더 중 상태 조정" 패턴)
  // 그 이후 새로 온 것만 센다. localStorage 기록은 벨을 열 때만 한다(렌더 중 부수효과 회피).
  const [lastSeen, setLastSeen] = useState<number | null>(() =>
    getLastSeenNoticeId(),
  );

  const maxNoticeId =
    status === "ready" && notices.length > 0
      ? notices.reduce((max, notice) => Math.max(max, notice.id), 0)
      : 0;

  if (status === "ready" && lastSeen === null) {
    setLastSeen(maxNoticeId);
  }

  const unreadCount =
    status === "ready" && lastSeen !== null
      ? notices.filter((notice) => notice.id > lastSeen).length
      : 0;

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

  const openPanel = () => {
    setIsOpen(true);
    // 목록을 여는 순간 전체 읽음 처리: 현재 최대 id를 기준선으로 저장한다.
    if (status === "ready") {
      setLastSeen(maxNoticeId);
      setLastSeenNoticeId(maxNoticeId);
    }
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        aria-label={
          unreadCount > 0
            ? `공지 알림 열기 · 안 읽음 ${unreadCount}건`
            : "공지 알림 열기"
        }
        aria-expanded={isOpen}
        aria-controls="mattermost-notification-panel"
        onClick={() => (isOpen ? setIsOpen(false) : openPanel())}
        className="relative grid size-9 place-items-center border-2 border-line bg-surface shadow-[2px_2px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      >
        <BellIcon />
        {unreadCount > 0 ? (
          <span className="absolute -right-2 -top-2 grid min-w-5 place-items-center border-2 border-line bg-accent-bright px-1 font-mono text-[10px] font-black leading-4 text-on-strong">
            {unreadCount > 99 ? "99+" : unreadCount}
          </span>
        ) : null}
      </button>

      {isOpen ? (
        <section
          id="mattermost-notification-panel"
          aria-label="새 공지 알림"
          className="fixed inset-x-4 top-16 z-50 border-2 border-line bg-surface shadow-[6px_6px_0_var(--theme-line)] sm:absolute sm:inset-x-auto sm:right-0 sm:top-full sm:mt-3 sm:w-[25rem]"
        >
          <div className="flex items-start justify-between gap-3 border-b-2 border-line bg-highlight p-4">
            <div>
              <p className="font-mono text-[10px] font-black tracking-[0.16em] text-content-muted">
                MATTERMOST NOTICE
              </p>
              <h2 className="mt-1 text-lg font-black">최근 공지</h2>
              <p className="mt-1 text-xs font-bold text-content-muted">
                전체공지와 내 반 공지를 최신순으로 보여줍니다.
              </p>
            </div>
            <MattermostPairingButton className="shrink-0 border-2 border-line bg-surface px-2.5 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)]" />
          </div>

          <div className="max-h-[min(30rem,calc(100dvh-9rem))] overflow-y-auto">
            <NoticeListView {...data} limit={BELL_PREVIEW_LIMIT} />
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
