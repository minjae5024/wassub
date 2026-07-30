"use client";

import { useEffect, useState } from "react";
import { getGitLabProject } from "@/features/gitlab/api/gitlab-project-api";
import { getWorkspaceAccess } from "@/features/workspace/api/workspace-api";

type NavigationState =
  | { status: "loading" }
  | { status: "ready"; projectName: string; webUrl: string }
  | { status: "error" };

const navigationClassName =
  "border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs";

export function GitLabDashboardWidgetNavigation() {
  const [state, setState] = useState<NavigationState>({ status: "loading" });

  useEffect(() => {
    const controller = new AbortController();

    async function loadProjectLink() {
      try {
        const access = await getWorkspaceAccess();
        const workspace =
          access.workspaces.find((item) => !item.readonly) ??
          access.workspaces[0];

        if (!workspace) {
          setState({ status: "error" });
          return;
        }

        const project = await getGitLabProject(
          workspace.workspaceId,
          controller.signal,
        );
        setState({
          status: "ready",
          projectName: project.name,
          webUrl: project.webUrl,
        });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") {
          return;
        }
        setState({ status: "error" });
      }
    }

    void loadProjectLink();
    return () => controller.abort();
  }, []);

  if (state.status === "ready") {
    return (
      <a
        href={state.webUrl}
        target="_blank"
        rel="noopener noreferrer"
        aria-label={`${state.projectName} GitLab 프로젝트로 이동`}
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
        state.status === "error"
          ? "연동된 GitLab 프로젝트 주소를 불러오지 못했습니다."
          : undefined
      }
      className={`${navigationClassName} cursor-not-allowed opacity-50`}
    >
      {state.status === "loading" ? "GitLab 확인 중" : "GitLab로 이동"}
    </button>
  );
}
