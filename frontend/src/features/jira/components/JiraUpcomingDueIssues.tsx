export type JiraUpcomingDueIssue = {
  id: string;
  title: string;
  status: string | null;
  daysLeft: number;
  dueDateLabel: string | null;
};

type JiraUpcomingDueIssuesProps = {
  issues: JiraUpcomingDueIssue[];
  errorMessage?: string | null;
};

export function JiraUpcomingDueIssues({
  issues,
  errorMessage,
}: JiraUpcomingDueIssuesProps) {
  const sortedIssues = [...issues]
    .sort((first, second) => first.daysLeft - second.daysLeft)
    .slice(0, 3);

  return (
    <section
      aria-labelledby="jira-upcoming-due-title"
      className="shrink-0 border-2 border-line bg-surface-subtle p-2"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3
          id="jira-upcoming-due-title"
          className="text-xs font-black text-content"
        >
          마감일 임박 미완료 이슈
        </h3>
        <span className="border border-line bg-highlight px-2 py-0.5 text-[10px] font-black text-content">
          마감 임박 {sortedIssues.length}건
        </span>
      </div>

      {errorMessage ? (
        <p
          role="alert"
          className="mt-2 border border-dashed border-danger bg-danger/10 p-3 text-center text-xs font-bold text-danger-content"
        >
          {errorMessage}
        </p>
      ) : sortedIssues.length > 0 ? (
        <ul className="mt-1.5 grid gap-1 sm:grid-cols-3">
          {sortedIssues.map((issue) => (
            <li
              key={issue.id}
              className="flex min-w-0 flex-col gap-1 border-2 border-line bg-surface px-2 py-1.5 transition-colors hover:border-accent"
            >
              <div className="flex min-w-0 items-center gap-2.5">
                <span className="shrink-0 font-mono text-xs font-black text-[#0052cc]">
                  {issue.id}
                </span>
                <span className="truncate text-xs font-black text-content">
                  {issue.title}
                </span>
              </div>

              <div className="flex shrink-0 items-center justify-between gap-1">
                <span className="border border-line bg-surface-subtle px-1.5 py-0.5 text-[9px] font-black text-content">
                  {issue.status ?? "상태 정보 없음"}
                </span>
                <span
                  className={`border border-line px-2 py-0.5 font-mono text-[10px] font-black ${
                    issue.daysLeft < 0
                      ? "bg-danger text-white"
                      : "bg-highlight text-content"
                  }`}
                >
                  {issue.daysLeft < 0
                    ? `지연 D+${Math.abs(issue.daysLeft)}`
                    : issue.daysLeft === 0
                      ? "D-Day"
                      : `D-${issue.daysLeft}`}{" "}
                  ({issue.dueDateLabel ?? "마감일 없음"})
                </span>
              </div>
            </li>
          ))}
        </ul>
      ) : (
        <p className="mt-2 border border-dashed border-line-subtle bg-surface p-3 text-center text-xs text-content-subtle">
          마감일이 임박한 미완료 이슈가 없습니다.
        </p>
      )}
    </section>
  );
}
