"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  jiraDashboardRepository,
  type JiraBoardResponse,
  type JiraStatusCategory,
} from "@/features/jira/api/jira-api";
import {
  getCachedJiraBoards,
  setCachedJiraBoards,
} from "@/features/jira/config/jira-board-cache";
import {
  clearSelectedJiraBoardId,
  getSelectedJiraBoardId,
  JIRA_BOARD_SELECTION_CHANGED_EVENT,
  setSelectedJiraBoardId,
} from "@/features/jira/config/jira-board-selection";
import {
  mapJiraDashboard,
  mapMyWorkIssue,
  type JiraDashboardViewModel,
} from "@/features/jira/model/jira-dashboard-mapper";
import { isJiraBoardUpdatedEvent } from "@/features/jira/model/jira-sse-event";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";
import { ApiRequestError } from "@/lib/api/http-client";

const POLLING_INTERVAL_MS = 30_000;
const SSE_REFRESH_DEBOUNCE_MS = 250;

export type JiraDashboardState =
  | { status: "loading" }
  | { status: "disconnected" }
  | { status: "boardRequired" }
  | { status: "empty" }
  | { status: "ready"; data: JiraDashboardViewModel }
  | { status: "error"; message: string };

export type JiraBoardDialogState = {
  open: boolean;
  boards: JiraBoardResponse[];
  isLoading: boolean;
  isRefreshing: boolean;
  selectingBoardId: number | null;
  staleWarning: string | null;
  message: string | null;
};

export type JiraTransitionResult =
  | { ok: true }
  | { ok: false; message: string };

const CLOSED_BOARD_DIALOG: JiraBoardDialogState = {
  open: false,
  boards: [],
  isLoading: false,
  isRefreshing: false,
  selectingBoardId: null,
  staleWarning: null,
  message: null,
};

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

function getDueIssuesErrorMessage(error: unknown) {
  if (error instanceof ApiRequestError && error.status === 429) {
    return "Jira 요청이 많아 마감 이슈를 갱신하지 못했습니다.";
  }
  return "마감 이슈를 불러오지 못했습니다. 칸반 정보는 계속 확인할 수 있습니다.";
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

function isBoardAccessError(error: unknown) {
  return (
    error instanceof ApiRequestError &&
    (error.status === 403 || error.status === 404)
  );
}

async function loadBoard(boardId: number, signal?: AbortSignal) {
  const [myWork, dueIssuesResult] = await Promise.all([
    jiraDashboardRepository.getMyWork(boardId, signal),
    jiraDashboardRepository
      .getDueIssues(boardId, signal)
      .then((data) => ({ ok: true, data }) as const)
      .catch((error: unknown) => ({ ok: false, error }) as const),
  ]);

  if (dueIssuesResult.ok) {
    const dueIssues = dueIssuesResult.data;
    return mapJiraDashboard(boardId, myWork, dueIssues);
  }

  if (isBoardAccessError(dueIssuesResult.error)) throw dueIssuesResult.error;
  return mapJiraDashboard(
    boardId,
    myWork,
    [],
    getDueIssuesErrorMessage(dueIssuesResult.error),
  );
}

export function useJiraDashboard() {
  const activeWorkspace = useActiveWorkspace();
  const [state, setState] = useState<JiraDashboardState>({
    status: "loading",
  });
  const [boardDialog, setBoardDialog] =
    useState<JiraBoardDialogState>(CLOSED_BOARD_DIALOG);
  const [transitioningIssueKey, setTransitioningIssueKey] = useState<
    string | null
  >(null);
  const stateRef = useRef(state);
  stateRef.current = state;
  const requestInFlight = useRef(false);
  const transitionInFlight = useRef(false);
  const pendingRefresh = useRef(false);
  const boardIdRef = useRef<number | null>(null);
  const refreshRef = useRef<(signal?: AbortSignal) => Promise<void>>(
    async () => undefined,
  );
  const lifecycleControllerRef = useRef<AbortController | null>(null);
  const sseDebounceTimerRef = useRef<number | null>(null);

  const selectBoard = useCallback(
    async (boardId: number, signal?: AbortSignal) => {
      setBoardDialog((current) => ({
        ...current,
        selectingBoardId: boardId,
        message: null,
      }));
      try {
        const data = await loadBoard(boardId, signal);
        boardIdRef.current = boardId;
        setState({ status: "ready", data });
        setSelectedJiraBoardId(boardId);
        setBoardDialog(CLOSED_BOARD_DIALOG);
        return true;
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") {
          return false;
        }
        setBoardDialog((current) => ({
          ...current,
          selectingBoardId: null,
          message: isBoardAccessError(error)
            ? "선택한 보드에 접근할 수 없습니다. 다른 보드를 선택해주세요."
            : getLoadErrorMessage(error),
        }));
        return false;
      }
    },
    [],
  );

  const refreshBoardList = useCallback(
    async (autoSelectSingle: boolean, signal?: AbortSignal) => {
      const cachedBoards = getCachedJiraBoards();
      setBoardDialog({
        open: true,
        boards: cachedBoards ?? [],
        isLoading: cachedBoards === null,
        isRefreshing: cachedBoards !== null,
        selectingBoardId: null,
        staleWarning: null,
        message: null,
      });

      try {
        const boards = await jiraDashboardRepository.getBoards(signal);
        setCachedJiraBoards(boards);
        if (boards.length === 0) {
          if (stateRef.current.status !== "ready") setState({ status: "empty" });
          setBoardDialog({
            open: true,
            boards: [],
            isLoading: false,
            isRefreshing: false,
            selectingBoardId: null,
            staleWarning: null,
            message: "접근 가능한 Jira 보드가 없습니다.",
          });
          return;
        }
        if (autoSelectSingle && boards.length === 1) {
          setBoardDialog((current) => ({
            ...current,
            boards,
            isLoading: false,
            isRefreshing: false,
          }));
          await selectBoard(boards[0].boardId, signal);
          return;
        }
        setBoardDialog({
          open: true,
          boards,
          isLoading: false,
          isRefreshing: false,
          selectingBoardId: null,
          staleWarning: null,
          message: null,
        });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (cachedBoards) {
          setBoardDialog({
            open: true,
            boards: cachedBoards,
            isLoading: false,
            isRefreshing: false,
            selectingBoardId: null,
            staleWarning:
              "보드 목록을 새로고침하지 못했습니다. 표시된 목록이 최신이 아닐 수 있습니다.",
            message: null,
          });
          return;
        }
        setBoardDialog({
          open: true,
          boards: [],
          isLoading: false,
          isRefreshing: false,
          selectingBoardId: null,
          staleWarning: null,
          message: getLoadErrorMessage(error),
        });
      }
    },
    [selectBoard],
  );

  const recoverBoardSelection = useCallback(
    async (signal?: AbortSignal) => {
      const connection = await jiraDashboardRepository
        .getConnection(signal)
        .catch(() => null);
      if (connection && !connection.connected) {
        clearSelectedJiraBoardId();
        boardIdRef.current = null;
        setBoardDialog(CLOSED_BOARD_DIALOG);
        setState({ status: "disconnected" });
        return;
      }
      clearSelectedJiraBoardId();
      boardIdRef.current = null;
      await refreshBoardList(true, signal);
    },
    [refreshBoardList],
  );

  const flushPendingRefresh = useCallback(() => {
    if (!pendingRefresh.current) return;
    pendingRefresh.current = false;
    queueMicrotask(() => void refreshRef.current());
  }, []);

  const refresh = useCallback(
    async (signal?: AbortSignal) => {
      const boardId = boardIdRef.current;
      if (boardId === null) return;
      if (requestInFlight.current || transitionInFlight.current) {
        pendingRefresh.current = true;
        return;
      }

      const requestSignal = signal ?? lifecycleControllerRef.current?.signal;
      if (requestSignal?.aborted) return;

      requestInFlight.current = true;
      try {
        const data = await loadBoard(boardId, requestSignal);
        setState({ status: "ready", data });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (isBoardAccessError(error)) {
          await recoverBoardSelection(requestSignal);
          return;
        }
        setState({ status: "error", message: getLoadErrorMessage(error) });
      } finally {
        requestInFlight.current = false;
        flushPendingRefresh();
      }
    },
    [flushPendingRefresh, recoverBoardSelection],
  );
  refreshRef.current = refresh;

  useWorkspaceEvent("jira.board.updated", (event) => {
    if (
      activeWorkspace.status !== "ready" ||
      !isJiraBoardUpdatedEvent(event) ||
      event.workspaceId !== activeWorkspace.workspace.workspaceId ||
      event.data.boardId !== boardIdRef.current
    ) {
      return;
    }

    if (sseDebounceTimerRef.current !== null) {
      window.clearTimeout(sseDebounceTimerRef.current);
    }
    sseDebounceTimerRef.current = window.setTimeout(() => {
      sseDebounceTimerRef.current = null;
      void refreshRef.current();
    }, SSE_REFRESH_DEBOUNCE_MS);
  });

  useEffect(() => {
    const controller = new AbortController();
    lifecycleControllerRef.current = controller;

    async function initialize() {
      requestInFlight.current = true;
      try {
        const connection =
          await jiraDashboardRepository.getConnection(controller.signal);
        if (!connection.connected) {
          setState({ status: "disconnected" });
          return;
        }

        const savedBoardId = getSelectedJiraBoardId();
        if (savedBoardId === null) {
          setState({ status: "boardRequired" });
          await refreshBoardList(true, controller.signal);
          return;
        }

        boardIdRef.current = savedBoardId;
        try {
          const data = await loadBoard(savedBoardId, controller.signal);
          setState({ status: "ready", data });
        } catch (error) {
          if (isBoardAccessError(error)) {
            await recoverBoardSelection(controller.signal);
            return;
          }
          throw error;
        }
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setState({ status: "error", message: getLoadErrorMessage(error) });
      } finally {
        requestInFlight.current = false;
        flushPendingRefresh();
      }
    }

    function handleBoardSelectionChanged(event: Event) {
      const boardId = (event as CustomEvent<number | null>).detail;
      if (
        boardId === null ||
        boardId === boardIdRef.current ||
        transitionInFlight.current
      ) {
        return;
      }
      void selectBoard(boardId);
    }

    function handleVisibilityChange() {
      if (document.visibilityState === "visible") {
        void refresh(controller.signal);
      }
    }

    void initialize();
    window.addEventListener(
      JIRA_BOARD_SELECTION_CHANGED_EVENT,
      handleBoardSelectionChanged,
    );
    document.addEventListener("visibilitychange", handleVisibilityChange);
    const intervalId = window.setInterval(
      () => void refresh(controller.signal),
      POLLING_INTERVAL_MS,
    );
    return () => {
      controller.abort();
      window.removeEventListener(
        JIRA_BOARD_SELECTION_CHANGED_EVENT,
        handleBoardSelectionChanged,
      );
      document.removeEventListener("visibilitychange", handleVisibilityChange);
      window.clearInterval(intervalId);
      if (lifecycleControllerRef.current === controller) {
        lifecycleControllerRef.current = null;
      }
    };
  }, [
    flushPendingRefresh,
    recoverBoardSelection,
    refresh,
    refreshBoardList,
    selectBoard,
  ]);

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
        const data = await loadBoard(
          boardId,
          lifecycleControllerRef.current?.signal,
        );
        setState({ status: "ready", data });
        return { ok: true };
      } catch (error) {
        setState({ status: "ready", data: previousData });
        if (isBoardAccessError(error)) {
          transitionInFlight.current = false;
          await recoverBoardSelection();
        }
        return { ok: false, message: getTransitionErrorMessage(error) };
      } finally {
        transitionInFlight.current = false;
        setTransitioningIssueKey(null);
        flushPendingRefresh();
      }
    },
    [flushPendingRefresh, recoverBoardSelection, state],
  );

  function closeBoardSelection() {
    setBoardDialog((current) => ({ ...current, open: false }));
    if (stateRef.current.status !== "ready") {
      setState({ status: "boardRequired" });
    }
  }

  return {
    state,
    boardDialog,
    transitioningIssueKey,
    transitionIssue,
    refresh,
    openBoardSelection: () => void refreshBoardList(true),
    closeBoardSelection,
    selectBoard: (boardId: number) => void selectBoard(boardId),
  };
}

export type JiraDashboardController = ReturnType<typeof useJiraDashboard>;
