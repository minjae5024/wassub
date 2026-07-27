export type JiraSprintSummaryProps = {
  totalStoryPoints: number;
  completedStoryPoints: number;
};

export function JiraSprintSummary({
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
      aria-label="스프린트 진행률"
      className="border-2 border-line bg-surface-subtle px-3 py-2 shadow-[2px_2px_0_var(--theme-line)]"
    >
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
