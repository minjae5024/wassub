"use client";

import { useEffect, useRef, useState } from "react";
import { getPolls, type PollList } from "@/features/poll/api/poll-api";
import { getPollErrorMessage } from "@/features/poll/model/poll-format";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";

export type PollListState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; data: PollList };

/**
 * 투표 목록을 로드하고, {@code poll.updated} SSE 이벤트가 오면 즉시 재조회한다. 프로바이더가
 * 활성 워크스페이스로 이벤트를 이미 필터링하므로 여기서는 목록만 다시 가져오면 된다.
 */
export function usePolls(workspaceId: number, enabled: boolean) {
  const [state, setState] = useState<PollListState>({ status: "loading" });
  const refreshRef = useRef<() => void>(() => {});

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    let active = true;

    async function loadOnce() {
      try {
        const data = await getPolls(workspaceId, controller.signal);
        if (active) setState({ status: "ready", data });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (active) setState({ status: "error", message: getPollErrorMessage(error) });
      }
    }

    refreshRef.current = () => void loadOnce();
    void loadOnce();
    return () => {
      active = false;
      controller.abort();
      refreshRef.current = () => {};
    };
  }, [enabled, workspaceId]);

  useWorkspaceEvent("poll.updated", () => refreshRef.current());

  return { state };
}
