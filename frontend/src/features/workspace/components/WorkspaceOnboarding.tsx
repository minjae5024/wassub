"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ApiRequestError } from "@/lib/api/http-client";
import {
  createWorkspace,
  getSetupProjects,
  getWorkspaceAccess,
  joinWorkspace,
  type GitLabProjectCandidate,
  type WorkspaceAccess,
} from "../api/workspace-api";
import { workspaceSetupStore } from "../storage/workspace-setup-store";

type OnboardingState =
  | { status: "loading" }
  | {
      status: "ready";
      access: WorkspaceAccess;
      projects: GitLabProjectCandidate[];
    }
  | { status: "error"; message: string };

function requestErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "워크스페이스 정보를 불러오지 못했습니다.";
  }
  if (error.status === 401) {
    return "로그인이 만료되었습니다. 다시 로그인해 주세요.";
  }
  if (error.status === 503 || error.status === 0) {
    return "서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.";
  }
  return error.message;
}

async function loadOnboardingData() {
  const access = await getWorkspaceAccess();
  const setupTicket = workspaceSetupStore.get();
  const projects =
    setupTicket && access.status === "PROJECT_OWNER_CONNECTION_PENDING"
      ? await getSetupProjects(setupTicket)
      : [];
  return { access, projects };
}

export function WorkspaceOnboarding() {
  const router = useRouter();
  const [state, setState] = useState<OnboardingState>({ status: "loading" });
  const [pendingId, setPendingId] = useState<number>();

  const applyOnboardingData = (data: Awaited<ReturnType<typeof loadOnboardingData>>) => {
    if (data.access.status === "JOINED") {
      workspaceSetupStore.clear();
      router.replace("/dashboard");
      return;
    }
    setState({ status: "ready", ...data });
  };

  const retry = async () => {
    setState({ status: "loading" });
    try {
      applyOnboardingData(await loadOnboardingData());
    } catch (error) {
      setState({ status: "error", message: requestErrorMessage(error) });
    }
  };

  useEffect(() => {
    void loadOnboardingData()
      .then((data) => {
        if (data.access.status === "JOINED") {
          workspaceSetupStore.clear();
          router.replace("/dashboard");
          return;
        }
        setState({ status: "ready", ...data });
      })
      .catch((error: unknown) => {
        setState({ status: "error", message: requestErrorMessage(error) });
      });
  }, [router]);

  const join = async (workspaceId: number) => {
    setPendingId(workspaceId);
    try {
      await joinWorkspace(workspaceId);
      workspaceSetupStore.clear();
      router.replace("/dashboard");
    } catch (error) {
      setState({ status: "error", message: requestErrorMessage(error) });
      setPendingId(undefined);
    }
  };

  const create = async (projectId: number) => {
    const setupTicket = workspaceSetupStore.get();
    if (!setupTicket) {
      setState({
        status: "error",
        message: "워크스페이스 설정 시간이 만료되었습니다. 다시 로그인해 주세요.",
      });
      return;
    }

    setPendingId(projectId);
    try {
      await createWorkspace(projectId, setupTicket);
      workspaceSetupStore.clear();
      router.replace("/dashboard");
    } catch (error) {
      setState({ status: "error", message: requestErrorMessage(error) });
      setPendingId(undefined);
    }
  };

  if (state.status === "loading") {
    return (
      <p role="status" className="font-sans text-sm text-content-muted">
        참여 가능한 워크스페이스를 확인하고 있습니다.
      </p>
    );
  }

  if (state.status === "error") {
    return (
      <div className="space-y-4">
        <p role="alert" className="font-sans text-sm leading-6 text-danger-content">
          {state.message}
        </p>
        <button
          type="button"
          onClick={() => void retry()}
          className="h-12 w-full border-2 border-line bg-line px-5 text-sm font-black text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)]"
        >
          다시 확인하기
        </button>
      </div>
    );
  }

  if (state.access.status === "JOIN_AVAILABLE") {
    return (
      <OnboardingList
        title="참여할 워크스페이스를 선택하세요."
        description="GitLab 프로젝트 멤버 정보와 일치하는 워크스페이스입니다."
        items={state.access.workspaces.map((workspace) => ({
          id: workspace.workspaceId,
          title: workspace.name,
          detail: "팀원으로 참여",
        }))}
        pendingId={pendingId}
        actionLabel="참여하기"
        onAction={join}
      />
    );
  }

  if (state.projects.length > 0) {
    return (
      <OnboardingList
        title="워크스페이스로 연결할 프로젝트를 선택하세요."
        description="Maintainer 권한이 있는 GitLab 프로젝트만 표시됩니다."
        items={state.projects.map((project) => ({
          id: project.projectId,
          title: project.projectName,
          detail: project.namespacePath,
        }))}
        pendingId={pendingId}
        actionLabel="워크스페이스 만들기"
        onAction={create}
      />
    );
  }

  return (
    <div className="space-y-4">
      <p className="font-sans text-sm leading-6 text-content-muted">
        아직 참여 가능한 워크스페이스가 없습니다. 프로젝트 Maintainer가 먼저
        워크스페이스를 생성한 뒤 다시 확인해 주세요.
      </p>
      <button
        type="button"
        onClick={() => void retry()}
        className="h-12 w-full border-2 border-line bg-line px-5 text-sm font-black text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)]"
      >
        다시 확인하기
      </button>
    </div>
  );
}

type OnboardingListProps = {
  title: string;
  description: string;
  items: { id: number; title: string; detail: string }[];
  pendingId?: number;
  actionLabel: string;
  onAction: (id: number) => Promise<void>;
};

function OnboardingList({
  title,
  description,
  items,
  pendingId,
  actionLabel,
  onAction,
}: OnboardingListProps) {
  return (
    <div>
      <h2 className="text-lg font-black">{title}</h2>
      <p className="mt-2 font-sans text-sm leading-6 text-content-muted">
        {description}
      </p>
      <ul className="mt-5 space-y-3">
        {items.map((item) => (
          <li
            key={item.id}
            className="border-2 border-line bg-canvas p-4 shadow-[3px_3px_0_var(--theme-line)]"
          >
            <p className="font-black">{item.title}</p>
            <p className="mt-1 truncate font-sans text-xs text-content-subtle">
              {item.detail}
            </p>
            <button
              type="button"
              disabled={pendingId !== undefined}
              aria-busy={pendingId === item.id}
              onClick={() => void onAction(item.id)}
              className="mt-3 min-h-10 w-full border-2 border-line bg-line px-3 text-xs font-black text-on-strong disabled:cursor-wait disabled:opacity-60"
            >
              {pendingId === item.id ? "처리 중..." : actionLabel}
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
