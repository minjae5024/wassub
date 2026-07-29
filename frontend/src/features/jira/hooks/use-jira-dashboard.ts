"use client";

import { useEffect, useRef, useState } from "react";
import { jiraDashboardRepository } from "@/features/jira/api/jira-api";
import {
  getSelectedJiraBoardId,
  setSelectedJiraBoardId,
} from "@/features/jira/config/jira-board-selection";
import {
  mapJiraDashboard,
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

function getErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "Jira 정보를 불러오지 못했습니다.";
  }
  if (error.status === 403) return "Jira 정보를 볼 권한이 없습니다.";
  if (error.status === 429) {
    return "Jira 요청이 많습니다. 잠시 후 자동으로 다시 시도합니다.";
  }
  if (error.status >= 500 || error.status === 0) {
    return "Jira 서버에 연결하지 못했습니다. 잠시 후 자동으로 다시 시도합니다.";
  }
  return error.message;
}

export function useJiraDashboard(): JiraDashboardState {
  const [state, setState] = useState<JiraDashboardState>({
    status: "loading",
  });
  const requestInFlight = useRef(false);

  useEffect(() => {
    const controller = new AbortController();

    async function load() {
      if (requestInFlight.current) return;
      requestInFlight.current = true;

      try {
        const connection =
          await jiraDashboardRepository.getConnection(controller.signal);
        if (!connection.connected) {
          console.log(`{ connection } first`)
          setState({ status: "disconnected" });
          return;
        }

        const boards = await jiraDashboardRepository.getBoards(controller.signal);
        if (boards.length === 0) {
          setState({ status: "empty" });
          return;
        }
        const savedBoardId = getSelectedJiraBoardId();
        const boardId = boards.some((board) => board.id === savedBoardId)
          ? savedBoardId!
          : boards[0].id;
        if (boardId !== savedBoardId) {
          setSelectedJiraBoardId(boardId);
        }
        const [dashboard, dueIssues] = await Promise.all([
          jiraDashboardRepository.getSprintDashboard(
            boardId,
            controller.signal,
          ),
          jiraDashboardRepository.getDueIssues(boardId, controller.signal),
        ]);
        const data = mapJiraDashboard(dashboard, dueIssues);
        setState(data ? { status: "ready", data } : { status: "empty" });
        console.log(`{ connection } second`)
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") {
          return;
        }
        setState({ status: "error", message: getErrorMessage(error) });
      } finally {
        requestInFlight.current = false;
      }
    }

    void load();
    const intervalId = window.setInterval(() => void load(), POLLING_INTERVAL_MS);

    return () => {
      controller.abort();
      window.clearInterval(intervalId);
    };
  }, []);

  return state;
}
