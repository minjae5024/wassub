export type JiraSprintSummaryProps = {
  sprintName: string;
  periodLabel: string;
  remainingDays: number | null;
  totalIssues: number;
  completedIssues: number;
  progressPct: number;
};

export function JiraSprintSummary({
  sprintName,
  periodLabel,
  remainingDays,
  totalIssues,
  completedIssues,
  progressPct,
}: JiraSprintSummaryProps) {
  const progress = Math.max(0, Math.min(100, progressPct));

  return (
    <section
      aria-label={`${sprintName} 진행률`}
      className="shrink-0 border-2 border-line bg-surface-subtle px-3 py-2"
    >
      <div className="mb-1.5 flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
        <strong className="font-mono text-xs font-black text-content">
          {sprintName}
        </strong>
        <div className="flex flex-wrap items-center gap-2 font-mono text-[10px] font-bold text-content-muted">
          <span>{periodLabel}</span>
          {remainingDays === null ? (
            <span className="bg-surface px-2 py-0.5 text-content-muted">
              종료일 없음
            </span>
          ) : (
            <span className="bg-highlight px-2 py-0.5 text-content">
              {remainingDays < 0
                ? `지연 D+${Math.abs(remainingDays)}`
                : remainingDays === 0
                  ? "D-Day"
                  : `D-${remainingDays}`}
            </span>
          )}
        </div>
      </div>
      <div className="flex items-center gap-3">
        <div
          role="progressbar"
          aria-label="스프린트 진행률"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={progress}
          className="h-3 min-w-0 flex-1 overflow-hidden border-2 border-line bg-surface"
        >
          <div
            className="h-full bg-success transition-[width] duration-500"
            style={{ width: `${progress}%` }}
          />
        </div>
        <strong className="shrink-0 font-mono text-sm font-black text-success">
          {progress}%
        </strong>
        <span className="shrink-0 font-mono text-[10px] font-bold text-content-muted">
          {completedIssues}/{totalIssues} 이슈
        </span>
      </div>
      {/* TODO(S15P11A502-6): 백엔드가 스토리 포인트 합계를 제공하면 별도 지표로 확장한다. */}
    </section>
  );
}
