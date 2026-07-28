import {
  GitLabActivitySummary,
  type GitLabCommit,
  type GitLabMergeRequest,
} from "@/features/gitlab/components/GitLabActivitySummary";

const gitLabMergeRequests: GitLabMergeRequest[] = [
  {
    id: "!5",
    title: "feat: 대시보드 위젯 및 모달 연동",
    approvals: { approved: 1, required: 2 },
  },
  {
    id: "!4",
    title: "feat: Jenkins Webhook 수신부",
    approvals: { approved: 0, required: 2 },
  },
];

const gitLabCommits: GitLabCommit[] = [
  {
    hash: "8a3f912",
    title: "feat: Jira 동적 웹훅 핸들러 추가",
    issueKey: "SCRUM-12",
  },
  {
    hash: "4e1d09a",
    title: "fix: Redis 커넥션 백오프 로직",
    issueKey: "SCRUM-09",
  },
];

export function GitLabDashboardWidgetContent() {
  return (
    <div className="relative z-[1] min-h-full">
      <GitLabActivitySummary
        mergeRequests={gitLabMergeRequests}
        commits={gitLabCommits}
        latestCommitTime="12분 전"
        hostLabel="Lab.ssafy.com"
      />
    </div>
  );
}
