"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getJenkinsConnection,
  getJenkinsJobStatuses,
  type JenkinsJobStatus,
} from "@/features/jenkins/api/jenkins-api";
import { ApiRequestError } from "@/lib/api/http-client";

export type JenkinsJobsState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; connected: boolean; jobs: JenkinsJobStatus[] };

/**
 * 1단 드롭다운 상태.
 *
 * Why 두 번 호출: `statuses`는 연동이 없어도 404 대신 빈 목록을 준다. 그래서 "미연동"과 "연동은
 * 됐지만 주입된 job 이 없음"을 목록만으로는 구분할 수 없어 `connection`을 함께 읽는다.
 *
 * Why enabled: 헤더는 모든 페이지에 마운트된다. 드롭다운을 한 번도 열지 않는 사용자에게 매
 * 페이지 이동마다 요청 두 개를 보내지 않는다.
 */
export function useJenkinsJobs(workspaceId: number | null, enabled: boolean) {
  const [state, setState] = useState<JenkinsJobsState>({ status: "loading" });
  const [reloadCount, setReloadCount] = useState(0);

  // Why 여기서 loading 으로: effect 안에서 동기적으로 setState 하면 연쇄 렌더가 된다
  // (`react-hooks/set-state-in-effect`). reload 는 이벤트 핸들러라 직접 바꿔도 된다.
  const reload = useCallback(() => {
    setState({ status: "loading" });
    setReloadCount((count) => count + 1);
  }, []);

  useEffect(() => {
    if (!enabled || workspaceId === null) return;

    const controller = new AbortController();

    void Promise.all([
      getJenkinsConnection(workspaceId, controller.signal),
      getJenkinsJobStatuses(workspaceId, controller.signal),
    ])
      .then(([connection, jobs]) => {
        setState({ status: "ready", connected: connection.connected, jobs });
      })
      .catch((cause: unknown) => {
        if (cause instanceof DOMException && cause.name === "AbortError") return;
        setState({ status: "error", message: jenkinsErrorMessage(cause) });
      });

    return () => controller.abort();
  }, [enabled, workspaceId, reloadCount]);

  return { state, reload };
}

/**
 * 사용자에게 보여줄 오류 문구.
 *
 * Why message 통과: 502(Jenkins 죽음·인증 실패), 409(비활성 job), 400(선택지 밖 값·비밀 파라미터)은
 * 백엔드가 원인을 특정한 한국어 문구를 준다. 우리가 다시 쓰면 정보를 잃는다.
 */
export function jenkinsErrorMessage(cause: unknown) {
  if (cause instanceof ApiRequestError) {
    if (cause.status === 401) return "로그인이 만료되었습니다.";
    if (cause.status === 403) return "권한이 없습니다.";
    return cause.message;
  }
  return "요청을 처리하지 못했습니다.";
}
