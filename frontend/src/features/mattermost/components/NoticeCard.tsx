"use client";

import {
  classNumberLabel,
  deadlineDDay,
  formatReceivedAt,
  isAnalysisFailed,
  isAnalysisPending,
  statusLabel,
  type NoticeAnalysis,
} from "@/features/mattermost/model/notice";

type NoticeCardProps = {
  notice: NoticeAnalysis;
  /** notice.posted SSE로 받은 제목(REST에는 없음). 없으면 요약을 제목처럼 쓴다. */
  title?: string;
  /** 클릭 시 상세 모달을 열 공지 id를 전달한다. */
  onSelect: (id: number) => void;
};

/** 벨 드롭다운·대시보드·목록이 공유하는 공지 카드. 클릭하면 상세 모달을 연다. */
export function NoticeCard({ notice, title, onSelect }: NoticeCardProps) {
  const scope = classNumberLabel(notice.classNumber);
  const dday = deadlineDDay(notice.deadline);
  const pending = isAnalysisPending(notice.status);
  const failed = isAnalysisFailed(notice.status);

  const heading = title ?? notice.summary ?? "새 공지";
  const description = pending
    ? "AI가 공지를 분석하고 있습니다."
    : title && notice.summary
      ? notice.summary
      : null;

  return (
    <button
      type="button"
      onClick={() => onSelect(notice.id)}
      className="group block w-full p-4 text-left transition-colors hover:bg-surface-subtle focus-visible:bg-surface-subtle focus-visible:outline-none"
    >
      <span className="flex flex-wrap items-center gap-2">
        <span className="border border-line bg-surface-subtle px-1.5 py-0.5 font-mono text-[9px] font-black">
          {scope}
        </span>
        {pending || failed ? (
          <span className="border border-line bg-surface px-1.5 py-0.5 font-mono text-[9px] font-black text-content-muted">
            {statusLabel(notice.status)}
          </span>
        ) : null}
        {notice.actionRequired ? (
          <span className="bg-danger px-1.5 py-0.5 font-mono text-[9px] font-black text-on-strong">
            조치 필요
          </span>
        ) : null}
        {dday ? (
          <span className="font-mono text-[10px] font-black text-danger-content">
            {dday}
          </span>
        ) : null}
      </span>
      <strong className="mt-2 block text-sm font-black leading-5">
        {heading}
      </strong>
      {description ? (
        <span className="mt-1 block text-xs font-medium leading-5 text-content-muted">
          {description}
        </span>
      ) : null}
      <span className="mt-2 block font-mono text-[10px] font-bold text-content-subtle">
        {formatReceivedAt(notice.createdAt)}
      </span>
    </button>
  );
}
