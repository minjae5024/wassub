"use client";

import { GitLabActivitySummary } from "@/features/gitlab/components/GitLabActivitySummary";
import {
  gitLabRequests,
  useGitLabResource,
} from "@/features/gitlab/hooks/use-gitlab-resource";
import { useGitLabSseRefresh } from "@/features/gitlab/hooks/use-gitlab-sse-refresh";
import { toGitLabMergeRequestView } from "@/features/gitlab/model/gitlab-view-model";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

export function GitLabDashboardWidgetContent() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId =
    activeWorkspace.status === "ready"
      ? activeWorkspace.workspace.workspaceId
      : null;
  const myWork = useGitLabResource(workspaceId, gitLabRequests.myWork);
  const currentUser = useGitLabResource(
    workspaceId,
    gitLabRequests.currentUser,
  );
  useGitLabSseRefresh({ workspaceId, refreshMyWork: myWork.refresh });

  if (
    activeWorkspace.status === "loading" ||
    myWork.status === "loading" ||
    currentUser.status === "loading"
  ) {
    return <CompactMessage message="GitLab 내 차례를 불러오는 중입니다." />;
  }

  if (activeWorkspace.status === "empty") {
    return <CompactMessage message="연결된 워크스페이스가 없습니다." />;
  }

  if (activeWorkspace.status === "error") {
    return <CompactMessage message="워크스페이스를 불러오지 못했습니다." />;
  }

  if (myWork.status === "error") {
    return (
      <CompactMessage
        message={myWork.error.message}
        actionLabel={myWork.error.requiresLogin ? "다시 로그인" : "다시 시도"}
        onAction={() => {
          if (myWork.error.requiresLogin) {
            window.location.assign("/login");
          } else {
            myWork.retry();
          }
        }}
      />
    );
  }
  if (currentUser.status === "error") {
    return (
      <CompactMessage
        message={currentUser.error.message}
        actionLabel={
          currentUser.error.requiresLogin ? "다시 로그인" : "다시 시도"
        }
        onAction={() => {
          if (currentUser.error.requiresLogin) {
            window.location.assign("/login");
          } else {
            currentUser.retry();
          }
        }}
      />
    );
  }

  if (myWork.status !== "ready" || currentUser.status !== "ready") {
    return <CompactMessage message="GitLab 정보를 준비하고 있습니다." />;
  }

  if (currentUser.data.gitlabUserId === null) {
    return <CompactMessage message="GitLab 사용자 정보를 확인할 수 없습니다." />;
  }

  const mergeRequests = myWork.data.items.map((item) =>
    toGitLabMergeRequestView(item),
  );
  const authoredMergeRequests = mergeRequests.filter(
    (item) => item.authorId === currentUser.data.gitlabUserId,
  );
  const reviewMergeRequests = mergeRequests.filter(
    (item) =>
      item.authorId !== null && item.authorId !== currentUser.data.gitlabUserId,
  );

  return (
    <div className="relative z-[1] h-full min-h-0">
      {myWork.refreshError ? (
        <p role="status" className="mb-2 text-xs font-bold text-danger-content">
          {myWork.refreshError}
        </p>
      ) : null}
      <GitLabActivitySummary
        authoredMergeRequests={authoredMergeRequests}
        reviewMergeRequests={reviewMergeRequests}
        truncated={myWork.data.truncated}
      />
    </div>
  );
}

function CompactMessage({
  message,
  actionLabel,
  onAction,
}: {
  message: string;
  actionLabel?: string;
  onAction?: () => void;
}) {
  return (
    <div className="flex h-full min-h-24 flex-col items-center justify-center gap-2 border-2 border-dashed border-line-subtle bg-surface-subtle p-4 text-center">
      <p className="text-xs font-bold text-content-muted">{message}</p>
      {actionLabel && onAction ? (
        <button
          type="button"
          onClick={(event) => {
            event.stopPropagation();
            onAction();
          }}
          className="border-2 border-line bg-surface px-2 py-1 font-mono text-[10px] font-black"
        >
          {actionLabel}
        </button>
      ) : null}
    </div>
  );
}
