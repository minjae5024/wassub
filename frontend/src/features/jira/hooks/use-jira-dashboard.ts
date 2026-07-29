"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  jiraDashboardRepository,
  type JiraStatusCategory,
} from "@/features/jira/api/jira-api";
import {
  getSelectedJiraBoardId,
  setSelectedJiraBoardId,
} from "@/features/jira/config/jira-board-selection";
import {
  mapJiraDashboard,
  mapMyWorkIssue,
  type JiraDashboardViewModel,
} from "@/features/jira/model/jira-dashboard-mapper";
import { ApiRequestError } from "@/lib/api/http-client";

const POLLING_INTERVAL_MS = 30_000;

export type JiraDashboardState =
  | { status: "loading" }
  | { status: "disconnected" }
  | { status: "empty" }
  | { status: "ready"; data: JiraDashboardViewModel }
  | { status: "error"; message: string };

export type JiraTransitionResult =
  | { ok: true }
  | { ok: false; message: string };

function getLoadErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "Jira 정보를 불러오지 못했습니다.";
  }
  if (error.status === 403) return "Jira를 다시 연동하거나 권한을 확인해주세요.";
  if (error.status === 404) return "Jira 연결 또는 조회 대상을 찾을 수 없습니다.";
  if (error.status === 429) return "Jira 요청이 많습니다. 잠시 후 다시 시도해주세요.";
  if (error.status === 503 || error.status === 0 || error.status >= 500) {
    return "Jira 서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.";
  }
  return error.message;
}

function getTransitionErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "상태를 변경하지 못해 원래 위치로 복구했습니다.";
  }
  if (error.status === 400) {
    return "이 전이는 Jira에서 추가 입력이 필요해 원래 위치로 복구했습니다.";
  }
  if (error.status === 409) {
    return "이 상태로 이동할 수 있는 Jira 워크플로 전이가 없습니다.";
  }
  if (error.status === 403) {
    return "상태 변경 권한이 없습니다. Jira를 다시 연동하거나 권한을 확인해주세요.";
  }
  if (error.status === 404) {
    return "Jira 연결 또는 대상 이슈를 찾을 수 없어 목록을 다시 확인해주세요.";
  }
  if (error.status === 429) {
    return "Jira 요청이 많습니다. 잠시 후 다시 시도해주세요.";
  }
  if (error.status === 503 || error.status === 0 || error.status >= 500) {
    return "Jira 연결에 실패해 원래 위치로 복구했습니다.";
  }
  return error.message;
}

async function loadBoard(boardId: number, signal?: AbortSignal) {
  const [myWork, dueIssues] = await Promise.all([
    jiraDashboardRepository.getMyWork(boardId, signal),
    jiraDashboardRepository.getDueIssues(boardId, signal),
  ]);
  return mapJiraDashboard(boardId, myWork, dueIssues);
}

export function useJiraDashboard() {
  const [state, setState] = useState<JiraDashboardState>({
    status: "loading",
  });
  const [transitioningIssueKey, setTransitioningIssueKey] = useState<
    string | null
  >(null);
  const requestInFlight = useRef(false);
  const transitionInFlight = useRef(false);
  const boardIdRef = useRef<number | null>(null);

  const refresh = useCallback(async (signal?: AbortSignal) => {
    const boardId = boardIdRef.current;
    if (
      boardId === null ||
      requestInFlight.current ||
      transitionInFlight.current
    ) {
      return;
    }
    requestInFlight.current = true;
    try {
      const data = await loadBoard(boardId, signal);
      setState({ status: "ready", data });
    } catch (error) {
      if (error instanceof DOMException && error.name === "AbortError") return;
      if (error instanceof ApiRequestError && error.status === 404) {
        const connection =
          await jiraDashboardRepository.getConnection(signal).catch(() => null);
        if (connection && !connection.connected) {
          setState({ status: "disconnected" });
          return;
        }
      }
      setState({ status: "error", message: getLoadErrorMessage(error) });
    } finally {
      requestInFlight.current = false;
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();

    async function initialize() {
      requestInFlight.current = true;
      try {
        const connection =
          await jiraDashboardRepository.getConnection(controller.signal);
        if (!connection.connected) {
          setState({ status: "disconnected" });
          return;
        }

        const boards = await jiraDashboardRepository.getBoards(controller.signal);
        if (boards.length === 0) {
          setState({ status: "empty" });
          return;
        }

        const savedBoardId = getSelectedJiraBoardId();
        const boardId = boards.some((board) => board.boardId === savedBoardId)
          ? savedBoardId!
          : boards[0].boardId;
        if (boardId !== savedBoardId) setSelectedJiraBoardId(boardId);
        boardIdRef.current = boardId;
        const data = await loadBoard(boardId, controller.signal);
        setState({ status: "ready", data });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (error instanceof ApiRequestError && error.status === 404) {
          const connection = await jiraDashboardRepository
            .getConnection(controller.signal)
            .catch(() => null);
          if (connection && !connection.connected) {
            setState({ status: "disconnected" });
            return;
          }
        }
        setState({ status: "error", message: getLoadErrorMessage(error) });
      } finally {
        requestInFlight.current = false;
      }
    }

    void initialize();
    const intervalId = window.setInterval(
      () => void refresh(controller.signal),
      POLLING_INTERVAL_MS,
    );
    return () => {
      controller.abort();
      window.clearInterval(intervalId);
    };
  }, [refresh]);

  const transitionIssue = useCallback(
    async (
      issueKey: string,
      targetStatusCategory: JiraStatusCategory,
    ): Promise<JiraTransitionResult> => {
      if (transitionInFlight.current) {
        return { ok: false, message: "다른 이슈의 상태를 변경하는 중입니다." };
      }

      const boardId = boardIdRef.current;
      const previousData = state.status === "ready" ? state.data : null;
      if (boardId === null || !previousData) {
        return { ok: false, message: "변경할 Jira 보드를 찾을 수 없습니다." };
      }
      setState({
        status: "ready",
        data: {
          ...previousData,
          issues: previousData.issues.map((issue) =>
            issue.id === issueKey
              ? {
                  ...issue,
                  status:
                    targetStatusCategory === "new"
                      ? "todo"
                      : targetStatusCategory === "indeterminate"
                        ? "inProgress"
                        : "done",
                }
              : issue,
          ),
        },
      });

      transitionInFlight.current = true;
      setTransitioningIssueKey(issueKey);
      try {
        const updated = await jiraDashboardRepository.transitionIssue(
          boardId,
          issueKey,
          targetStatusCategory,
        );
        setState((current) =>
          current.status === "ready"
            ? {
                status: "ready",
                data: {
                  ...current.data,
                  issues: current.data.issues.map((issue) =>
                    issue.id === issueKey ? mapMyWorkIssue(updated) : issue,
                  ),
                },
              }
            : current,
        );
        transitionInFlight.current = false;
        const data = await loadBoard(boardId);
        setState({ status: "ready", data });
        return { ok: true };
      } catch (error) {
        if (error instanceof ApiRequestError && error.status === 404) {
          const connection = await jiraDashboardRepository
            .getConnection()
            .catch(() => null);
          setState(
            connection && !connection.connected
              ? { status: "disconnected" }
              : { status: "ready", data: previousData },
          );
        } else {
          setState({ status: "ready", data: previousData });
        }
        return { ok: false, message: getTransitionErrorMessage(error) };
      } finally {
        transitionInFlight.current = false;
        setTransitioningIssueKey(null);
      }
    },
    [state],
  );

  return { state, transitioningIssueKey, transitionIssue, refresh };
}
