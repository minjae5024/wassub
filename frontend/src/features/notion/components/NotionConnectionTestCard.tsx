"use client";

import { useEffect, useState } from "react";
import { NotionConnectButton } from "@/features/notion/components/NotionConnectButton";
import {
  getWorkspaceAccess,
  type WorkspaceSummary,
} from "@/features/workspace/api/workspace-api";

type State =
  | { status: "loading" }
  | { status: "ready"; workspace: WorkspaceSummary }
  | { status: "unavailable"; message: string };

export function NotionConnectionTestCard() {
  const [state, setState] = useState<State>({ status: "loading" });

  useEffect(() => {
    let active = true;

    getWorkspaceAccess()
      .then((access) => {
        if (!active) return;
        const ownerWorkspace = access.workspaces.find(
          (workspace) => workspace.role === "OWNER",
        );
        setState(
          ownerWorkspace
            ? { status: "ready", workspace: ownerWorkspace }
            : {
                status: "unavailable",
                message: "Notion 연결은 Workspace OWNER만 시작할 수 있습니다.",
              },
        );
      })
      .catch(() => {
        if (active) {
          setState({
            status: "unavailable",
            message: "Workspace 정보를 불러오지 못했습니다.",
          });
        }
      });

    return () => {
      active = false;
    };
  }, []);

  return (
    <section className="mt-6 border-2 border-line bg-surface p-5 shadow-[4px_4px_0_var(--theme-line)]">
      <p className="text-[10px] font-black uppercase tracking-[0.16em] text-content-subtle">
        Notion OAuth Test
      </p>
      <h3 className="mt-1 text-lg font-black">Notion 연결 테스트</h3>

      {state.status === "loading" ? (
        <p role="status" className="mt-3 text-sm text-content-muted">
          Workspace 정보를 확인하고 있습니다.
        </p>
      ) : null}

      {state.status === "unavailable" ? (
        <p className="mt-3 text-sm text-content-muted">{state.message}</p>
      ) : null}

      {state.status === "ready" ? (
        <>
          <p className="mt-3 text-sm text-content-muted">
            {state.workspace.name} Workspace에서 OAuth 승인 화면을 엽니다.
          </p>
          <NotionConnectButton workspaceId={state.workspace.workspaceId} />
        </>
      ) : null}
    </section>
  );
}
