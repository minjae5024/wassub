import {
  GitLabActivitySummary,
  type GitLabMergeRequest,
} from "@/features/gitlab/components/GitLabActivitySummary";

const previewAuthoredMergeRequests: GitLabMergeRequest[] = [
  {
    id: "!5",
    title: "feat: 대시보드 위젯 및 모달 연동",
    author: "나",
    approvals: { approved: 1, required: 2 },
    pipelineStatus: "passed",
  },
];

const previewReviewMergeRequests: GitLabMergeRequest[] = [
  {
    id: "!4",
    title: "feat: Jenkins Webhook 수신부",
    author: "박싸피",
    approvals: { approved: 0, required: 2 },
    pipelineStatus: "failed",
    pipelineFailureReason: "테스트 2건 실패",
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
          내가 등록했거나 리뷰어로 지정된 Open MR 구성을 확인합니다.
        </p>
      </header>

      <GitLabActivitySummary
        authoredMergeRequests={previewAuthoredMergeRequests}
        reviewMergeRequests={previewReviewMergeRequests}
      />
    </main>
  );
}
