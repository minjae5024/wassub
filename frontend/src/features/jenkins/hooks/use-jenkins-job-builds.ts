"use client";

import { useCallback, useRef, useState } from "react";
import {
  getJenkinsJobBuilds,
  type JenkinsBuildSummary,
} from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { ApiRequestError } from "@/lib/api/http-client";

export type JenkinsJobBuildsEntry =
  | { status: "loading" }
  /**
   * `notFound`는 Jenkins 에서 사라진 job 이다.
   *
   * 1단 목록은 우리 DB 의 마지막 상태를 보여주므로 삭제된 job 도 원래 색으로 남는다. 호버해서
   * 404 를 확인한 뒤에야 알 수 있어, 이 값으로 행을 회색 + 경고로 바꾼다. 목록에서 빼지는
   * 않는다 — 빼면 "주입 해제"로 정리할 방법이 사라진다.
   */
  | { status: "error"; message: string; notFound: boolean }
  | { status: "ready"; builds: JenkinsBuildSummary[] };

/**
 * 2단 호버용 최근 빌드. job 이름별로 캐시한다.
 *
 * Why 캐시: 1단과 달리 이 엔드포인트는 Jenkins 를 실제로 호출한다. 드롭다운을 열어둔 동안 같은
 * job 위를 여러 번 지나도 한 번만 부른다.
 *
 * 캐시는 드롭다운을 닫으면 사라진다(이 hook 이 목록과 함께 언마운트된다). 열어둔 상태에서 우리가
 * 빌드를 실행한 경우에는 `refresh` 로 직접 무효화해야 한다 — 그러지 않으면 방금 만든 빌드가
 * 목록에 안 나타난다(실측: Jenkins 는 #23 인데 화면은 #22).
 */
export function useJenkinsJobBuilds(workspaceId: number | null) {
  const [entries, setEntries] = useState<
    Record<string, JenkinsJobBuildsEntry>
  >({});
  const requested = useRef(new Set<string>());

  const load = useCallback(
    (jobName: string, force = false) => {
      if (workspaceId === null) return;
      if (!force && requested.current.has(jobName)) return;
      requested.current.add(jobName);
      // Why force 에서 loading 으로 바꾸지 않는가: 이미 보고 있는 목록이 잠깐 사라지지 않게 한다.
      if (!force) {
        setEntries((current) => ({
          ...current,
          [jobName]: { status: "loading" },
        }));
      }

      void getJenkinsJobBuilds(workspaceId, jobName)
        .then((history) => {
          setEntries((current) => ({
            ...current,
            [jobName]: { status: "ready", builds: history.builds },
          }));
        })
        .catch((cause: unknown) => {
          // Why 캐시에서 제거: 일시적 오류(502)면 다시 호버할 때 재시도할 수 있어야 한다.
          requested.current.delete(jobName);
          setEntries((current) => ({
            ...current,
            [jobName]: {
              status: "error",
              message: jenkinsErrorMessage(cause),
              notFound:
                cause instanceof ApiRequestError && cause.status === 404,
            },
          }));
        });
    },
    [workspaceId],
  );

  const refresh = useCallback(
    (jobName: string) => load(jobName, true),
    [load],
  );

  return { entries, load, refresh };
}
