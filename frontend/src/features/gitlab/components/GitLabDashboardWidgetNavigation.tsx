"use client";

import {
  gitLabRequests,
  useGitLabResource,
} from "@/features/gitlab/hooks/use-gitlab-resource";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

const navigationClassName =
  "border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs";

export function GitLabDashboardWidgetNavigation() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId =
    activeWorkspace.status === "ready"
      ? activeWorkspace.workspace.workspaceId
      : null;
  const repository = useGitLabResource(
    workspaceId,
    gitLabRequests.repository,
  );

  if (repository.status === "ready") {
    return (
      <a
        href={repository.data.project.webUrl}
        target="_blank"
        rel="noopener noreferrer"
        aria-label={`${repository.data.project.name} GitLab 프로젝트로 이동`}
        className={navigationClassName}
      >
        GitLab로 이동
      </a>
    );
  }

  return (
    <button
      type="button"
      disabled
      title={
        repository.status === "error"
          ? repository.error.message
          : undefined
      }
      className={`${navigationClassName} cursor-not-allowed opacity-50`}
    >
      {repository.status === "loading" || activeWorkspace.status === "loading"
        ? "GitLab 확인 중"
        : "GitLab로 이동"}
    </button>
  );
}
