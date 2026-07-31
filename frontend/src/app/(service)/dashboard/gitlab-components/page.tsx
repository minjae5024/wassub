import {
  GitLabActivitySummary,
  type GitLabMergeRequest,
} from "@/features/gitlab/components/GitLabActivitySummary";
import { toGitLabMergeRequestView } from "@/features/gitlab/model/gitlab-view-model";

const commonItem = {
  webUrl: "https://lab.ssafy.com/example/project/-/merge_requests/1",
  sourceBranch: "feature/S15P11A502-32-gitlab",
  targetBranch: "develop",
  reviewers: [],
  userNotesCount: 0,
  detailedMergeStatus: "mergeable",
  createdAt: "2026-07-30T00:00:00Z",
  updatedAt: "2026-07-30T01:00:00Z",
};

const previewAuthoredMergeRequests: GitLabMergeRequest[] = [
  {
    ...toGitLabMergeRequestView({
      ...commonItem,
      reason: "READY_TO_MERGE",
      iid: 5,
      title: "[S15P11A502-32] 대시보드 위젯 및 모달 연동",
      author: {
        id: 1,
        username: "viewer",
        displayName: "나",
        avatarUrl: null,
      },
    }),
    previewPipelineStatus: "passed",
  },
];

const previewReviewMergeRequests: GitLabMergeRequest[] = [
  {
    ...toGitLabMergeRequestView({
      ...commonItem,
      reason: "REVIEW_REQUESTED",
      iid: 4,
      title: "[S15P11A502-41][S15P11A502-42] Jenkins Webhook 수신부",
      author: {
        id: 2,
        username: "review-author",
        displayName: "박싸피",
        avatarUrl: null,
      },
    }),
    previewPipelineStatus: "failed",
    previewPipelineFailureReason: "테스트 2건 실패",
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
          성공·실패·진행 중 파이프라인 Mock은 이 미리보기에서만 사용합니다.
        </p>
      </header>

      <GitLabActivitySummary
        authoredMergeRequests={previewAuthoredMergeRequests}
        reviewMergeRequests={previewReviewMergeRequests}
      />
    </main>
  );
}
