"use client";

import { useCallback, useRef, useState } from "react";
import {
  getJenkinsJobParameters,
  type JenkinsJobParameter,
} from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";

export type JenkinsJobParametersEntry =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; parameters: JenkinsJobParameter[] };

/**
 * job 별 파라미터 정의. 이력과 같은 시점(항목이 열릴 때)에 불러 캐시한다.
 *
 * Why 미리 필요한가: PASSWORD 파라미터가 있는 job 은 서버가 무조건 400 으로 거절하므로 빌드 버튼
 * 자체를 숨겨야 한다(§5-2 #3). 누른 뒤에야 알 수 있으면 무조건 실패하는 버튼을 두게 된다.
 *
 * Why 전체 job 을 미리 부르지 않는가: 이 호출은 Jenkins 를 실제로 읽는다. 드롭다운을 열 때마다
 * job 수만큼 호출하지 않고, 사용자가 그 job 을 열었을 때만 부른다.
 */
export function useJenkinsJobParameters(workspaceId: number | null) {
  const [entries, setEntries] = useState<
    Record<string, JenkinsJobParametersEntry>
  >({});
  const requested = useRef(new Set<string>());

  const load = useCallback(
    (jobName: string) => {
      if (workspaceId === null || requested.current.has(jobName)) return;
      requested.current.add(jobName);
      setEntries((current) => ({ ...current, [jobName]: { status: "loading" } }));

      void getJenkinsJobParameters(workspaceId, jobName)
        .then((result) => {
          setEntries((current) => ({
            ...current,
            [jobName]: { status: "ready", parameters: result.parameters },
          }));
        })
        .catch((cause: unknown) => {
          requested.current.delete(jobName);
          setEntries((current) => ({
            ...current,
            [jobName]: { status: "error", message: jenkinsErrorMessage(cause) },
          }));
        });
    },
    [workspaceId],
  );

  return { entries, load };
}
