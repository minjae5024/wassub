"use client";

import { useEffect, useState, type ReactNode } from "react";
import { NoticeCard } from "@/features/mattermost/components/NoticeCard";
import { NoticeDetail } from "@/features/mattermost/components/NoticeDetail";
import { useNotices, type NoticesState } from "@/features/mattermost/hooks/use-notices";

type NoticeListViewProps = NoticesState & {
  /** notice.posted SSE로 받은 noticeId → title 캐시. */
  titles: Record<number, string>;
  /** 최대 표시 개수(벨 드롭다운 등). 미지정 시 전체. */
  limit?: number;
  /** 공지가 하나도 없을 때 대신 보여줄 내용. */
  emptyState?: ReactNode;
};

/**
 * 공지 목록 표현 전용. 데이터는 호출부가 주입한다(조회하지 않음). 상세 모달을 소유한다.
 * 벨은 배지 계산과 목록에 하나의 {@link useNotices}를 공유하려고 이 뷰를 직접 쓴다.
 */
export function NoticeListView({
  status,
  notices,
  error,
  titles,
  limit,
  emptyState,
}: NoticeListViewProps) {
  const [selectedId, setSelectedId] = useState<number | null>(null);

  if (status === "loading") {
    return (
      <ul aria-hidden className="divide-y-2 divide-line">
        {Array.from({ length: 3 }).map((_, index) => (
          <li key={index} className="space-y-2 p-4">
            <div className="h-3 w-24 bg-surface-subtle" />
            <div className="h-4 w-3/4 bg-surface-subtle" />
            <div className="h-3 w-1/2 bg-surface-subtle" />
          </li>
        ))}
      </ul>
    );
  }

  if (status === "error") {
    return <p className="p-4 text-xs font-bold text-danger-content">{error}</p>;
  }

  if (notices.length === 0) {
    return (
      emptyState ?? (
        <p className="p-6 text-center text-xs font-bold text-content-muted">
          아직 도착한 공지가 없습니다.
        </p>
      )
    );
  }

  const visible = limit ? notices.slice(0, limit) : notices;

  return (
    <>
      <ul className="divide-y-2 divide-line">
        {visible.map((notice) => (
          <li key={notice.id}>
            <NoticeCard
              notice={notice}
              title={titles[notice.id]}
              onSelect={setSelectedId}
            />
          </li>
        ))}
      </ul>
      {selectedId !== null ? (
        <NoticeDetailModal
          id={selectedId}
          onClose={() => setSelectedId(null)}
        />
      ) : null}
    </>
  );
}

type NoticeListProps = {
  limit?: number;
  emptyState?: ReactNode;
};

/** 스스로 공지를 조회하는 목록. 대시보드 위젯 등 단독 사용처가 쓴다. */
export function NoticeList({ limit, emptyState }: NoticeListProps) {
  // 판별 유니온(NoticesState)을 개별 prop으로 풀면 상관관계가 깨지므로 통째로 스프레드한다.
  const data = useNotices();
  return <NoticeListView {...data} limit={limit} emptyState={emptyState} />;
}

function NoticeDetailModal({
  id,
  onClose,
}: {
  id: number;
  onClose: () => void;
}) {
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
        aria-label="공지 상세"
        className="max-h-[85vh] w-full max-w-lg overflow-y-auto border-2 border-line bg-canvas p-6 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <div className="mb-4 flex justify-end">
          <button
            type="button"
            aria-label="닫기"
            onClick={onClose}
            className="grid size-7 place-items-center border-2 border-line bg-surface font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ✕
          </button>
        </div>
        <NoticeDetail id={id} />
      </section>
    </div>
  );
}
