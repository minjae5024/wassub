"use client";

import { useEffect, useState } from "react";
import {
  disconnectNotion,
  getNotionConnection,
  type NotionConnection,
} from "@/features/notion/api/notion-api";
import { NotionConnectButton } from "@/features/notion/components/NotionConnectButton";
import { NotionModal } from "@/features/notion/components/NotionModal";
import {
  getWorkspaceAccess,
  type WorkspaceSummary,
} from "@/features/workspace/api/workspace-api";
import { ApiRequestError } from "@/lib/api/http-client";

type State =
  | { status: "loading" }
  | { status: "no-owner" }
  | { status: "error"; message: string }
  | {
      status: "ready";
      workspace: WorkspaceSummary;
      connection: NotionConnection;
    };

const FAILURE_MESSAGES: Record<string, string> = {
  ACCESS_DENIED: "Notion 연결 승인이 취소되었습니다.",
  TOKEN_EXCHANGE_FAILED: "Notion 인증 정보를 교환하지 못했습니다. 다시 연결해 주세요.",
  CONNECTION_SAVE_FAILED: "Notion 연결 정보를 저장하지 못했습니다. 다시 시도해 주세요.",
};

function readCallbackNotice() {
  if (typeof window === "undefined") return null;
  const params = new URLSearchParams(window.location.search);
  if (params.get("notion") === "connected") {
    return { kind: "success" as const, message: "Notion 연결이 완료되었습니다." };
  }
  if (params.get("notion") === "failed") {
    const reason = params.get("reason") ?? "";
    return {
      kind: "error" as const,
      message: FAILURE_MESSAGES[reason] ?? "Notion 연결에 실패했습니다. 다시 시도해 주세요.",
    };
  }
  return null;
}

export function NotionConnectionTestCard() {
  const [state, setState] = useState<State>({ status: "loading" });
  const [callbackNotice] = useState<ReturnType<typeof readCallbackNotice>>(readCallbackNotice);
  const [reloadVersion, setReloadVersion] = useState(0);
  const [isDisconnectOpen, setIsDisconnectOpen] = useState(false);
  const [isDisconnecting, setIsDisconnecting] = useState(false);
  const [disconnectError, setDisconnectError] = useState<string | null>(null);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (!params.has("notion")) return;
    params.delete("notion");
    params.delete("reason");
    const query = params.toString();
    window.history.replaceState(
      window.history.state,
      "",
      `${window.location.pathname}${query ? `?${query}` : ""}${window.location.hash}`,
    );
  }, []);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      setState({ status: "loading" });
      try {
        const access = await getWorkspaceAccess();
        const workspace = access.workspaces.find((item) => !item.readonly) ?? access.workspaces[0];
        if (!workspace) {
          setState({ status: "no-owner" });
          return;
        }
        const connection = await getNotionConnection(
          workspace.workspaceId,
          controller.signal,
        );
        if (!controller.signal.aborted) {
          setState({ status: "ready", workspace, connection });
        }
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setState({
          status: "error",
          message:
            error instanceof ApiRequestError
              ? error.message
              : "Notion 연결 상태를 불러오지 못했습니다.",
        });
      }
    }

    void load();
    return () => controller.abort();
  }, [reloadVersion]);

  async function disconnect(workspaceId: number) {
    if (isDisconnecting) return;
    setIsDisconnecting(true);
    setDisconnectError(null);
    try {
      await disconnectNotion(workspaceId);
      setIsDisconnectOpen(false);
      setReloadVersion((value) => value + 1);
    } catch (error) {
      setDisconnectError(
        error instanceof ApiRequestError ? error.message : "Notion 연결을 해제하지 못했습니다.",
      );
    } finally {
      setIsDisconnecting(false);
    }
  }

  return (
    <section
      aria-labelledby="notion-connection-heading"
      className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">
            Notion
          </p>
          <h3 id="notion-connection-heading" className="mt-1 text-lg font-black">
            Notion Workspace
          </h3>
        </div>
        <span className="border-2 border-line px-2 py-1 text-xs font-black">
          {state.status === "ready"
            ? getConnectionLabel(state.connection)
            : "확인 중"}
        </span>
      </div>

      {callbackNotice ? (
        <p
          role={callbackNotice.kind === "error" ? "alert" : "status"}
          className={`mt-5 border-l-4 bg-surface-subtle px-3 py-2 text-sm ${
            callbackNotice.kind === "error" ? "border-danger text-danger-content" : "border-success"
          }`}
        >
          {callbackNotice.message}
        </p>
      ) : null}

      {state.status === "loading" ? (
        <p className="mt-5 text-sm text-content-muted">연결 상태를 확인하는 중입니다.</p>
      ) : null}
      {state.status === "no-owner" ? (
        <p className="mt-5 text-sm text-content-muted">
          사용할 수 있는 SSAGY 워크스페이스가 없습니다.
        </p>
      ) : null}
      {state.status === "error" ? (
        <div className="mt-5">
          <p role="alert" className="text-sm text-danger-content">{state.message}</p>
          <button
            type="button"
            onClick={() => setReloadVersion((value) => value + 1)}
            className="mt-3 border-2 border-line bg-surface px-3 py-2 text-xs font-black"
          >
            다시 시도
          </button>
        </div>
      ) : null}
      {state.status === "ready" ? (
        <div className="mt-5">
          <p className="text-sm font-black">{state.workspace.name}</p>
          {state.connection.connected ? (
            <div className="mt-2">
              <p className="text-sm text-content-muted">
                {state.connection.workspaceIcon ? `${state.connection.workspaceIcon} ` : ""}
                {state.connection.workspaceName ?? "이름 없는 Notion Workspace"}
              </p>
              {state.connection.status === "REAUTH_REQUIRED" ? (
                <div className="mt-4">
                  <p className="mb-3 text-xs leading-5 text-content-muted">같은 Notion Workspace로 재연결하면 기존 설정을 보존합니다. 다른 Workspace를 선택하면 템플릿, Database 설정과 공용 페이지 분류가 삭제됩니다.</p>
                  {state.workspace.role === "OWNER" ? (
                    <NotionConnectButton workspaceId={state.workspace.workspaceId} reconnect />
                  ) : (
                    <OwnerOnlyNotice />
                  )}
                </div>
              ) : null}
              {state.workspace.role === "OWNER" ? (
                <button
                  type="button"
                  onClick={() => setIsDisconnectOpen(true)}
                  className="mt-4 border-2 border-line bg-surface px-3 py-2 text-xs font-black text-danger-content"
                >
                  Notion 연결 해제
                </button>
              ) : (
                <div className="mt-4"><OwnerOnlyNotice /></div>
              )}
            </div>
          ) : (
            <div className="mt-4">
              <p className="mb-3 text-sm leading-6 text-content-muted">
                Notion을 연결하면 워크스페이스의 Notion 정보를 사용할 수 있습니다.
              </p>
              {state.workspace.role === "OWNER" ? (
                <NotionConnectButton workspaceId={state.workspace.workspaceId} />
              ) : (
                <OwnerOnlyNotice />
              )}
            </div>
          )}
        </div>
      ) : null}
      {isDisconnectOpen && state.status === "ready" ? (
        <NotionModal
          title="Notion 연결 해제"
          description="연결을 해제하면 저장된 템플릿, Database 설정과 공용 페이지 분류가 삭제됩니다. 기존 Notion 문서와 SSAGY 문서 생성 이력은 삭제되지 않습니다."
          onClose={() => !isDisconnecting && setIsDisconnectOpen(false)}
        >
          <div className="p-5">
            <p className="text-sm leading-6">정말 연결을 해제하시겠습니까?</p>
            {disconnectError ? <p role="alert" className="mt-3 text-sm text-danger-content">{disconnectError}</p> : null}
            <div className="mt-5 flex justify-end gap-2">
              <button type="button" disabled={isDisconnecting} onClick={() => setIsDisconnectOpen(false)} className="border-2 border-line bg-surface px-4 py-2 text-sm font-black">취소</button>
              <button type="button" disabled={isDisconnecting} onClick={() => void disconnect(state.workspace.workspaceId)} className="border-2 border-line bg-danger px-4 py-2 text-sm font-black text-on-strong disabled:opacity-50">
                {isDisconnecting ? "해제 중…" : "연결 해제"}
              </button>
            </div>
          </div>
        </NotionModal>
      ) : null}
    </section>
  );
}

function OwnerOnlyNotice() {
  return <p className="text-xs text-content-muted">연결 관리는 Workspace OWNER만 할 수 있습니다.</p>;
}

function getConnectionLabel(connection: NotionConnection) {
  return connection.connected && connection.status === "ACTIVE"
    ? "연동됨"
    : connection.status === "REAUTH_REQUIRED"
      ? "재인증 필요"
      : connection.connected
        ? "처리 중"
        : "미연동";
}
