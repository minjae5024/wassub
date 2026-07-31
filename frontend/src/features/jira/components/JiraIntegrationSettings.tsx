"use client";

import { useEffect, useState } from "react";
import {
  jiraDashboardRepository,
  type JiraBoardResponse,
  type JiraConnectionResponse,
} from "@/features/jira/api/jira-api";
import { JiraConnectButton } from "@/features/jira/components/JiraConnectButton";
import { setCachedJiraBoards } from "@/features/jira/config/jira-board-cache";
import {
  getSelectedJiraBoardId,
  setSelectedJiraBoardId,
} from "@/features/jira/config/jira-board-selection";
import { ApiRequestError } from "@/lib/api/http-client";

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | {
      status: "ready";
      connection: JiraConnectionResponse;
      boards: JiraBoardResponse[];
      selectedBoardId: number | null;
      selectingBoardId: number | null;
      selectionError: string | null;
    };

export function JiraIntegrationSettings() {
  const [state, setState] = useState<State>({ status: "loading" });

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      try {
        const connection =
          await jiraDashboardRepository.getConnection(controller.signal);
        if (!connection.connected) {
          setState({
            status: "ready",
            connection,
            boards: [],
            selectedBoardId: null,
            selectingBoardId: null,
            selectionError: null,
          });
          return;
        }

        const boards = await jiraDashboardRepository.getBoards(controller.signal);
        setCachedJiraBoards(boards);
        const savedBoardId = getSelectedJiraBoardId();
        const selectedBoardId = boards.some(
          (board) => board.boardId === savedBoardId,
        )
          ? savedBoardId
          : null;
        setState({
          status: "ready",
          connection,
          boards,
          selectedBoardId,
          selectingBoardId: null,
          selectionError: null,
        });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setState({
          status: "error",
          message:
            error instanceof ApiRequestError
              ? error.message
              : "Jira 연동 정보를 불러오지 못했습니다.",
        });
      }
    }

    void load();
    return () => controller.abort();
  }, []);

  return (
    <section
      aria-labelledby="jira-integration-heading"
      className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6"
    >
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">
            Jira
          </p>
          <h3 id="jira-integration-heading" className="mt-1 text-lg font-black">
            Jira Cloud
          </h3>
        </div>
        <span className="border-2 border-line px-2 py-1 text-xs font-black">
          {state.status === "ready" && state.connection.connected
            ? "연동됨"
            : "미연동"}
        </span>
      </div>

      {state.status === "loading" ? (
        <p className="mt-5 text-sm text-content-muted">연동 상태를 확인하는 중입니다.</p>
      ) : null}
      {state.status === "error" ? (
        <p role="alert" className="mt-5 text-sm text-danger-content">
          {state.message}
        </p>
      ) : null}
      {state.status === "ready" && !state.connection.connected ? (
        <div>
          <p className="mt-5 text-sm leading-6 text-content-muted">
            Jira를 연결하면 대시보드에서 스프린트와 이슈 현황을 확인할 수 있습니다.
          </p>
          <JiraConnectButton />
        </div>
      ) : null}
      {state.status === "ready" && state.connection.connected ? (
        <div className="mt-5">
          {state.connection.siteUrl ? (
            <p className="mb-4 break-all text-xs text-content-muted">
              {state.connection.siteUrl}
            </p>
          ) : null}
          {state.boards.length > 0 ? (
            <label className="block text-sm font-black">
              대시보드 보드
              <select
                value={state.selectedBoardId ?? ""}
                disabled={state.selectingBoardId !== null}
                onChange={(event) => {
                  const selectedBoardId = Number(event.target.value);
                  setState({
                    ...state,
                    selectingBoardId: selectedBoardId,
                    selectionError: null,
                  });
                  void jiraDashboardRepository
                    .getMyWork(selectedBoardId)
                    .then(() => {
                      setSelectedJiraBoardId(selectedBoardId);
                      setState({
                        ...state,
                        selectedBoardId,
                        selectingBoardId: null,
                        selectionError: null,
                      });
                    })
                    .catch((error: unknown) => {
                      setState({
                        ...state,
                        selectingBoardId: null,
                        selectionError:
                          error instanceof ApiRequestError
                            ? error.message
                            : "선택한 보드를 확인하지 못했습니다.",
                      });
                    });
                }}
                className="mt-2 block w-full border-2 border-line bg-canvas px-3 py-2 font-sans text-sm text-content"
              >
                <option value="" disabled>
                  보드를 선택해주세요
                </option>
                {state.boards.map((board) => (
                  <option key={board.boardId} value={board.boardId}>
                    {board.projectName} · {board.name}
                  </option>
                ))}
              </select>
              {state.selectingBoardId !== null ? (
                <span className="mt-2 block text-xs text-content-muted">
                  선택한 보드의 접근 권한을 확인하는 중입니다.
                </span>
              ) : null}
              {state.selectionError ? (
                <span
                  role="alert"
                  className="mt-2 block text-xs text-danger-content"
                >
                  {state.selectionError}
                </span>
              ) : null}
            </label>
          ) : (
            <p className="text-sm text-content-muted">
              접근 가능한 Jira 보드가 없습니다.
            </p>
          )}
        </div>
      ) : null}
    </section>
  );
}
