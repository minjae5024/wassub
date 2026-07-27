import {
  GitLabActivitySummary,
  type GitLabCommit,
  type GitLabMergeRequest,
} from "@/features/gitlab/components/GitLabActivitySummary";

const previewMergeRequests: GitLabMergeRequest[] = [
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

const previewCommits: GitLabCommit[] = [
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

export default function GitLabComponentsPreviewPage() {
  return (
    <main className="mx-auto w-full max-w-3xl">
      <header className="mb-6">
        <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
          Component preview
        </p>
        <h1 className="mt-2 font-mono text-3xl font-black tracking-[-0.05em]">
          GitLab 대시보드 컴포넌트
        </h1>
        <p className="mt-2 text-sm text-content-muted">
          Open MR과 최근 커밋 현황의 화면 구성을 확인합니다.
        </p>
      </header>

      <GitLabActivitySummary
        mergeRequests={previewMergeRequests}
        commits={previewCommits}
        latestCommitTime="12분 전"
        hostLabel="Lab.ssafy.com"
      />
    </main>
  );
}
