export type GitLabMergeRequest = {
  id: string;
  title: string;
  approvals: {
    approved: number;
    required: number;
  };
};

export type GitLabCommit = {
  hash: string;
  title: string;
  issueKey?: string;
};

export type GitLabActivitySummaryProps = {
  mergeRequests: GitLabMergeRequest[];
  commits: GitLabCommit[];
  latestCommitTime: string;
  hostLabel: string;
};

const JIRA_COLOR = "#0052cc";

export function GitLabActivitySummary({
  mergeRequests,
  commits,
  latestCommitTime,
  hostLabel,
}: GitLabActivitySummaryProps) {
  return (
    <section
      aria-labelledby="gitlab-activity-title"
      className="flex min-h-full min-w-0 flex-col"
    >
      <header className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <h3
            id="gitlab-activity-title"
            className="text-xs font-black text-content"
          >
            커밋 &amp; MR 현황
          </h3>
          <span className="border border-line bg-surface px-1.5 py-0.5 font-mono text-[9px] font-black text-content">
            {mergeRequests.length} Open MRs
          </span>
        </div>
        <span className="text-[10px] font-black text-content-muted">
          상세보기 →
        </span>
      </header>

      <div className="mt-2 flex-1 space-y-1 border-2 border-line bg-surface-subtle p-2">
        <ActivityHeading>Open Merge Requests</ActivityHeading>
        {mergeRequests.length > 0 ? (
          <ul className="space-y-1.5">
            {mergeRequests.map((mergeRequest) => (
              <li
                key={mergeRequest.id}
                className="flex items-center justify-between gap-2 border-2 border-line bg-surface p-1 text-xs"
              >
                <div className="flex min-w-0 items-center gap-2">
                  <span className="shrink-0 border border-line bg-surface px-1 py-0.5 font-mono text-[9px] font-black">
                    MR {mergeRequest.id}
                  </span>
                  <span className="truncate font-black text-content">
                    {mergeRequest.title}
                  </span>
                </div>
                <span className="shrink-0 font-mono text-[10px] font-black text-accent">
                  {mergeRequest.approvals.approved}/
                  {mergeRequest.approvals.required} Approved
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <EmptyActivity message="열린 Merge Request가 없습니다." />
        )}

        <ActivityHeading>최근 커밋 내역</ActivityHeading>
        {commits.length > 0 ? (
          <ul className="space-y-1.5">
            {commits.map((commit) => (
              <li
                key={commit.hash}
                className="flex items-center justify-between gap-2 border-2 border-line bg-surface p-1 text-xs"
              >
                <div className="flex min-w-0 items-center gap-2">
                  <span className="shrink-0 border border-line bg-surface px-1 py-0.5 font-mono text-[9px] font-black">
                    {commit.hash}
                  </span>
                  <span className="truncate font-bold text-content">
                    {commit.title}
                  </span>
                </div>
                {commit.issueKey ? (
                  <span
                    className="shrink-0 font-mono text-[10px] font-black"
                    style={{ color: JIRA_COLOR }}
                  >
                    {commit.issueKey}
                  </span>
                ) : (
                  <span className="shrink-0 border border-danger bg-danger-surface px-1 py-0.5 text-[9px] font-black text-danger-content">
                    No Jira Key
                  </span>
                )}
              </li>
            ))}
          </ul>
        ) : (
          <EmptyActivity message="최근 커밋이 없습니다." />
        )}
      </div>

      <footer className="mt-2 flex flex-wrap items-center justify-between gap-2 border-t border-line pt-1.5 text-[10px] font-bold text-content-muted">
        <span>마지막 커밋 {latestCommitTime}</span>
        <span>{hostLabel}</span>
      </footer>
    </section>
  );
}

function ActivityHeading({ children }: { children: string }) {
  return (
    <h4 className="pt-1 text-[9px] font-black uppercase tracking-wider text-content-muted">
      {children}
    </h4>
  );
}

function EmptyActivity({ message }: { message: string }) {
  return (
    <p className="border border-dashed border-line-subtle bg-surface-subtle p-3 text-center text-[10px] text-content-subtle">
      {message}
    </p>
  );
}
