"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getJenkinsBuildDetail,
  type JenkinsBuildAnalysis,
  type JenkinsBuildDetail,
} from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";

export type JenkinsBuildDetailState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; detail: JenkinsBuildDetail };

/** 3단 상세. 같은 모양의 응답이 `aiAnalysis`까지 실어 주므로 새로고침 후에도 화면이 복원된다. */
export function useJenkinsBuildDetail(
  workspaceId: number,
  jobName: string,
  buildNumber: number,
) {
  const [state, setState] = useState<JenkinsBuildDetailState>({
    status: "loading",
  });
  const [reloadCount, setReloadCount] = useState(0);

  const reload = useCallback(() => setReloadCount((count) => count + 1), []);

  useEffect(() => {
    const controller = new AbortController();

    void getJenkinsBuildDetail(
      workspaceId,
      jobName,
      buildNumber,
      controller.signal,
    )
      .then((detail) => setState({ status: "ready", detail }))
      .catch((cause: unknown) => {
        if (cause instanceof DOMException && cause.name === "AbortError") return;
        setState({ status: "error", message: jenkinsErrorMessage(cause) });
      });

    return () => controller.abort();
  }, [workspaceId, jobName, buildNumber, reloadCount]);

  // Why REST 재조회: 이벤트는 식별자만 싣고 분석 본문을 싣지 않는다(ADR-0009·0018, decisions/006).
  // 정확히 1회 발행되므로 중복 제거는 필요 없다.
  useWorkspaceEvent("jenkins.analysis.completed", (event) => {
    if (!isThisBuild(event.data, jobName, buildNumber)) return;
    reload();
  });

  /** 낙관적 갱신. 전송 직후 SSE 를 기다리지 않고 로딩 상태로 바꾼다. */
  const applyAnalysis = useCallback((analysis: JenkinsBuildAnalysis) => {
    setState((current) =>
      current.status === "ready"
        ? { status: "ready", detail: { ...current.detail, aiAnalysis: analysis } }
        : current,
    );
  }, []);

  return { state, reload, applyAnalysis };
}

function isThisBuild(data: unknown, jobName: string, buildNumber: number) {
  if (!data || typeof data !== "object") return false;
  const payload = data as { jobName?: unknown; buildNumber?: unknown };
  return payload.jobName === jobName && payload.buildNumber === buildNumber;
}
