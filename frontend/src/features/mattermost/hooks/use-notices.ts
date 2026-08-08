"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { getNotices } from "@/features/mattermost/api/mattermost-api";
import type { NoticeAnalysis } from "@/features/mattermost/model/notice";
import { isNoticePostedEvent } from "@/features/mattermost/model/notice-sse-event";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";
import { ApiRequestError } from "@/lib/api/http-client";

// notice.posted 도착 후 목록을 다시 부르기까지의 디바운스. 연속 게시를 한 번의 refetch로 합친다.
const REFETCH_DEBOUNCE_MS = 400;

export type NoticesState =
  | { status: "loading"; notices: null; error: null }
  | { status: "ready"; notices: NoticeAnalysis[]; error: null }
  | { status: "error"; notices: null; error: string };

function describeError(error: unknown): string {
  if (error instanceof ApiRequestError) {
    if (error.status === 401) return "로그인이 만료되었습니다. 다시 로그인해 주세요.";
    return error.message;
  }
  return "공지를 불러오지 못했습니다.";
}

/**
 * 공지 목록 조회 + `notice.posted` SSE 연동.
 * - 최초 1회 로딩, 이후 SSE 도착 시 디바운스 refetch(폴링 안 함).
 * - title은 REST에 없어 SSE로 받은 값을 세션 동안 캐시(noticeId → title)한다.
 * - 배경 refetch 실패는 기존 목록을 유지한다(첫 로딩 실패만 error 노출).
 */
export function useNotices() {
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<NoticesState>({
    status: "loading",
    notices: null,
    error: null,
  });
  const [titles, setTitles] = useState<Record<number, string>>({});
  const refetchTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    void getNotices(controller.signal)
      .then((notices) => {
        if (!controller.signal.aborted) {
          setState({ status: "ready", notices, error: null });
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        // 배경 refetch 실패 시 기존 ready 데이터는 유지한다.
        setState((prev) =>
          prev.status === "ready"
            ? prev
            : { status: "error", notices: null, error: describeError(error) },
        );
      });
    return () => controller.abort();
  }, [attempt]);

  const refetch = useCallback(() => setAttempt((value) => value + 1), []);

  useWorkspaceEvent("notice.posted", (event) => {
    if (!isNoticePostedEvent(event)) return;
    setTitles((current) => ({
      ...current,
      [event.data.noticeId]: event.data.title,
    }));
    if (refetchTimerRef.current) clearTimeout(refetchTimerRef.current);
    refetchTimerRef.current = setTimeout(
      () => setAttempt((value) => value + 1),
      REFETCH_DEBOUNCE_MS,
    );
  });

  useEffect(
    () => () => {
      if (refetchTimerRef.current) clearTimeout(refetchTimerRef.current);
    },
    [],
  );

  return { ...state, titles, refetch };
}
