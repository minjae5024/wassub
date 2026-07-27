export type JiraUpcomingDueIssue = {
  id: string;
  title: string;
  status: "To Do" | "In Progress";
  daysLeft: number;
  dueDateLabel: string;
};

type JiraUpcomingDueIssuesProps = {
  issues: JiraUpcomingDueIssue[];
};

export function JiraUpcomingDueIssues({
  issues,
}: JiraUpcomingDueIssuesProps) {
  const sortedIssues = [...issues].sort(
    (first, second) => first.daysLeft - second.daysLeft,
  );

  return (
    <section
      aria-labelledby="jira-upcoming-due-title"
      className="border-2 border-line bg-surface-subtle p-2.5 shadow-[2px_2px_0_var(--theme-line)]"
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

      {sortedIssues.length > 0 ? (
        <ul className="mt-2 space-y-1.5">
          {sortedIssues.map((issue) => (
            <li
              key={issue.id}
              className="flex flex-col gap-2 border-2 border-line bg-surface px-2.5 py-2 transition-colors hover:border-accent sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="flex min-w-0 items-center gap-2.5">
                <span className="shrink-0 font-mono text-xs font-black text-[#0052cc]">
                  {issue.id}
                </span>
                <span className="truncate text-xs font-black text-content">
                  {issue.title}
                </span>
              </div>

              <div className="flex shrink-0 items-center gap-2">
                <span className="border border-line bg-surface-subtle px-1.5 py-0.5 text-[9px] font-black text-content">
                  {issue.status}
                </span>
                <span
                  className={`border border-line px-2 py-0.5 font-mono text-[10px] font-black ${
                    issue.daysLeft <= 1
                      ? "bg-danger text-white"
                      : "bg-highlight text-content"
                  }`}
                >
                  D-{Math.max(0, issue.daysLeft)} ({issue.dueDateLabel})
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
