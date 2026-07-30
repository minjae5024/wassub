import {
  GitLabActivitySummary,
  type GitLabMergeRequest,
} from "@/features/gitlab/components/GitLabActivitySummary";

const authoredMergeRequests: GitLabMergeRequest[] = [
  {
    id: "!5",
    title: "feat: 대시보드 위젯 및 모달 연동",
    author: "나",
    approvals: { approved: 1, required: 2 },
    pipelineStatus: "passed",
  },
];

const reviewMergeRequests: GitLabMergeRequest[] = [
  {
    id: "!4",
    title: "feat: Jenkins Webhook 수신부",
    author: "박싸피",
    approvals: { approved: 0, required: 2 },
    pipelineStatus: "failed",
    pipelineFailureReason: "테스트 2건 실패",
  },
];

export function GitLabDashboardWidgetContent() {
  return (
    <div className="relative z-[1] h-full min-h-0">
      <GitLabActivitySummary
        authoredMergeRequests={authoredMergeRequests}
        reviewMergeRequests={reviewMergeRequests}
      />
    </div>
  );
}
