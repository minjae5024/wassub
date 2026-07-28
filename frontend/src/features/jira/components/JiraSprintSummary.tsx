export type JiraSprintSummaryProps = {
  sprintName: string;
  periodLabel: string;
  remainingDays: number;
  totalStoryPoints: number;
  completedStoryPoints: number;
};

export function JiraSprintSummary({
  sprintName,
  periodLabel,
  remainingDays,
  totalStoryPoints,
  completedStoryPoints,
}: JiraSprintSummaryProps) {
  const progress =
    totalStoryPoints > 0
      ? Math.min(
          100,
          Math.round((completedStoryPoints / totalStoryPoints) * 100),
        )
      : 0;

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
          <span className="bg-highlight px-2 py-0.5 text-content">
            D-{Math.max(0, remainingDays)}
          </span>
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
          {completedStoryPoints}/{totalStoryPoints} SP
        </span>
      </div>
    </section>
  );
}
