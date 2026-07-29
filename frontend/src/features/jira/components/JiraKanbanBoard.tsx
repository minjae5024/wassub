export type JiraKanbanStatus = "todo" | "inProgress" | "done";

export type JiraKanbanIssue = {
  id: string;
  title: string;
  priority: "High" | "Medium" | "Low" | null;
  status: JiraKanbanStatus;
};

type JiraKanbanBoardProps = {
  ownerName: string;
  issues: JiraKanbanIssue[];
  className?: string;
};

const columns: {
  status: JiraKanbanStatus;
  label: string;
  dotClassName: string;
  badgeClassName: string;
}[] = [
  {
    status: "todo",
    label: "To Do",
    dotClassName: "border border-line bg-surface",
    badgeClassName: "bg-surface text-content",
  },
  {
    status: "inProgress",
    label: "In Progress",
    dotClassName: "bg-accent",
    badgeClassName: "bg-accent text-on-strong",
  },
  {
    status: "done",
    label: "Done",
    dotClassName: "bg-success",
    badgeClassName: "bg-success text-on-strong",
  },
];

export function JiraKanbanBoard({
  issues,
  className = "",
}: JiraKanbanBoardProps) {
  return (
    <section
      aria-labelledby="jira-kanban-title"
      className={`flex min-h-0 flex-col ${className}`}
    >
      <div className="flex flex-wrap items-center justify-between gap-1">
        <h3 id="jira-kanban-title" className="text-xs font-black text-content">
          내 담당 이슈 칸반보드
        </h3>
        <span className="text-[10px] font-medium text-content-subtle">
          팀 전체 이슈는 상세 화면에서 확인
        </span>
      </div>

      <div className="mt-1.5 grid min-h-0 flex-1 gap-2 sm:grid-cols-3">
        {columns.map((column) => {
          const columnIssues = issues.filter(
            (issue) => issue.status === column.status,
          );

          return (
            <div
              key={column.status}
              className="flex min-h-0 min-w-0 flex-col border-2 border-line bg-surface-subtle p-1.5"
            >
              <div className="flex items-center justify-between border-b-2 border-line pb-1 font-mono text-[10px] font-black uppercase tracking-wider">
                <span className="flex items-center gap-1.5">
                  <span
                    aria-hidden="true"
                    className={`size-2 rounded-full ${column.dotClassName}`}
                  />
                  {column.label}
                </span>
                <span
                  className={`border border-line px-1.5 py-0.5 text-[9px] ${column.badgeClassName}`}
                >
                  {columnIssues.length}
                </span>
              </div>

              <ul className="mt-1.5 flex flex-1 flex-col gap-1.5">
                {columnIssues.map((issue) => (
                  <li
                    key={issue.id}
                    className="border-2 border-line bg-surface p-1.5 shadow-[2px_2px_0_var(--theme-line)]"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="bg-[#0052cc] px-1 py-0.5 font-mono text-[9px] font-black text-white">
                        {issue.id}
                      </span>
                      <span
                        className={`border border-line px-1 text-[9px] font-black ${
                          issue.priority === "High"
                            ? "bg-danger text-white"
                            : "bg-surface text-content-muted"
                        }`}
                      >
                        {issue.priority ?? "미설정"}
                      </span>
                    </div>
                    <p className="mt-1 line-clamp-1 text-[11px] font-black leading-snug">
                      {issue.title}
                    </p>
                  </li>
                ))}
                {columnIssues.length === 0 ? (
                  <li className="border border-dashed border-line-subtle p-2 text-center text-[10px] text-content-subtle">
                    이슈 없음
                  </li>
                ) : null}
              </ul>
            </div>
          );
        })}
      </div>
    </section>
  );
}
