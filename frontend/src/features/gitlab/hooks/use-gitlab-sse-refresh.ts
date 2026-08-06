"use client";

import { useCallback, useEffect, useRef } from "react";
import {
  isAiReviewCompletedEvent,
  isGitLabMergeRequestEvent,
  isGitLabNoteEvent,
} from "@/features/gitlab/model/gitlab-sse-event";
import {
  useWorkspaceEvent,
  useWorkspaceSseStatus,
} from "@/features/workspace/components/WorkspaceSseProvider";

const SSE_REFRESH_DEBOUNCE_MS = 250;

type Refresh = () => void | Promise<unknown>;

export function useGitLabSseRefresh({
  workspaceId,
  selectedIid,
  refreshMyWork,
  refreshFlow,
  refreshReview,
}: {
  workspaceId: number | null;
  selectedIid?: number | null;
  refreshMyWork: Refresh;
  refreshFlow?: Refresh;
  refreshReview?: Refresh;
}) {
  const status = useWorkspaceSseStatus();
  const timerRef = useRef<number | null>(null);
  const pendingRef = useRef({ myWork: false, flow: false, review: false });
  const connectedOnceRef = useRef(false);
  const disconnectedAfterConnectionRef = useRef(false);

  useEffect(() => {
    connectedOnceRef.current = false;
    disconnectedAfterConnectionRef.current = false;
    pendingRef.current = { myWork: false, flow: false, review: false };
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
  }, [workspaceId]);

  const flush = useCallback(() => {
    const pending = pendingRef.current;
    pendingRef.current = { myWork: false, flow: false, review: false };
    const requests: Array<void | Promise<unknown>> = [];
    if (pending.myWork) requests.push(refreshMyWork());
    if (pending.flow && refreshFlow) requests.push(refreshFlow());
    if (pending.review && refreshReview) requests.push(refreshReview());
    void Promise.all(requests);
  }, [refreshFlow, refreshMyWork, refreshReview]);

  const schedule = useCallback(
    (targets: Partial<typeof pendingRef.current>) => {
      pendingRef.current = { ...pendingRef.current, ...targets };
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
      timerRef.current = window.setTimeout(() => {
        timerRef.current = null;
        flush();
      }, SSE_REFRESH_DEBOUNCE_MS);
    },
    [flush],
  );

  useWorkspaceEvent("gitlab.merge_request", (event) => {
    if (!isGitLabMergeRequestEvent(event)) return;
    schedule({ myWork: true, flow: Boolean(refreshFlow) });
  });

  useWorkspaceEvent("gitlab.note", (event) => {
    if (!isGitLabNoteEvent(event) || !refreshFlow) return;
    schedule({
      flow: true,
      review: selectedIid === event.data.mrIid && Boolean(refreshReview),
    });
  });

  useWorkspaceEvent("ai.review.completed", (event) => {
    if (!isAiReviewCompletedEvent(event) || !refreshFlow) return;
    schedule({
      flow: true,
      review: selectedIid === event.data.mrIid && Boolean(refreshReview),
    });
  });

  useEffect(() => {
    if (status === "connected") {
      if (connectedOnceRef.current && disconnectedAfterConnectionRef.current) {
        schedule({ myWork: true, flow: Boolean(refreshFlow) });
      }
      connectedOnceRef.current = true;
      disconnectedAfterConnectionRef.current = false;
    } else if (connectedOnceRef.current && status !== "idle") {
      disconnectedAfterConnectionRef.current = true;
    }
  }, [refreshFlow, schedule, status]);

  useEffect(
    () => () => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
    },
    [],
  );
}
