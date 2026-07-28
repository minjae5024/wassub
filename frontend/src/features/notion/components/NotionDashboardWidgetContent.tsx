const pinnedNotices = [
  {
    label: "필독",
    title: "중간 발표 자료 제출 안내",
    updatedAt: "오늘 14:20",
  },
  {
    label: "일정",
    title: "이번 주 코드 리뷰 일정",
    updatedAt: "어제 18:10",
  },
] as const;

const recentDocuments = [
  {
    title: "Sprint 3 회고",
    author: "김싸피",
    updatedAt: "12분 전",
  },
  {
    title: "대시보드 위젯 API 명세",
    author: "이싸피",
    updatedAt: "1시간 전",
  },
  {
    title: "7월 4주차 데일리 스크럼",
    author: "박싸피",
    updatedAt: "어제",
  },
] as const;

export function NotionDashboardWidgetContent() {
  return (
    <div className="relative z-[1] flex min-h-full min-w-0 flex-col gap-2">
      <section
        aria-labelledby="notion-pinned-title"
        className="shrink-0 border-2 border-line bg-surface-subtle p-2"
      >
        <div className="flex items-center justify-between gap-3">
          <h3 id="notion-pinned-title" className="text-xs font-black">
            중요 문서
          </h3>
          <span className="text-[10px] font-bold text-content-subtle">
            {pinnedNotices.length}개
          </span>
        </div>
        <ul className="mt-1.5 grid gap-1.5 sm:grid-cols-2 md:grid-cols-1 xl:grid-cols-2">
          {pinnedNotices.map((notice) => (
            <li
              key={notice.title}
              className="flex min-w-0 items-center gap-2 border-2 border-line bg-highlight px-2 py-1.5"
            >
              <span className="shrink-0 font-mono text-[9px] font-black">
                {notice.label}
              </span>
              <strong className="min-w-0 flex-1 truncate text-xs">
                {notice.title}
              </strong>
              <time className="shrink-0 text-[9px] text-content-muted">
                {notice.updatedAt}
              </time>
            </li>
          ))}
        </ul>
      </section>

      <section
        aria-labelledby="notion-recent-title"
        className="min-h-0 flex-1 border-2 border-line bg-surface-subtle p-2"
      >
        <div className="flex items-center justify-between gap-3">
          <h3 id="notion-recent-title" className="text-xs font-black">
            최근 수정 문서
          </h3>
          <span className="text-[10px] font-bold text-content-subtle">
            전체 보기
          </span>
        </div>
        <ol className="mt-1">
          {recentDocuments.map((document) => (
            <li
              key={document.title}
              className="flex min-w-0 items-center gap-2 border-b border-line-subtle py-1.5 last:border-b-0"
            >
              <span
                aria-hidden="true"
                className="grid size-7 shrink-0 place-items-center bg-surface-subtle font-mono text-xs font-black"
              >
                N
              </span>
              <span className="min-w-0 flex-1">
                <strong className="block truncate text-xs">
                  {document.title}
                </strong>
                <span className="mt-0.5 block truncate text-[10px] text-content-muted">
                  {document.author} · {document.updatedAt}
                </span>
              </span>
            </li>
          ))}
        </ol>
      </section>
    </div>
  );
}
