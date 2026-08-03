"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getGitLabMergeRequestReview,
  getGitLabMergeRequestFlow,
  getGitLabMyWork,
  getGitLabRepositoryView,
  type GitLabMergeRequestReview,
} from "@/features/gitlab/api/gitlab-views-api";
import { getMe } from "@/features/auth/api/auth-api";
import { ApiRequestError } from "@/lib/api/http-client";

export type GitLabResourceState<T> =
  | { status: "idle" | "loading"; data: null; error: null }
  | { status: "ready"; data: T; error: null }
  | { status: "error"; data: null; error: GitLabResourceError };

export type GitLabResourceError = {
  status: number;
  message: string;
  requiresLogin: boolean;
};

function describeError(error: unknown): GitLabResourceError {
  const status = error instanceof ApiRequestError ? error.status : 0;
  const messages: Record<number, string> = {
    401: "로그인이 만료되었습니다. 다시 로그인해 주세요.",
    403: "이 워크스페이스의 GitLab 정보를 볼 권한이 없습니다.",
    404: "GitLab 정보를 제공하는 API를 찾을 수 없습니다.",
    409: "GitLab 인증이 만료되었습니다. 다시 로그인해 주세요.",
    429: "GitLab 요청이 많습니다. 잠시 후 다시 시도해 주세요.",
    502: "GitLab 응답을 처리하지 못했습니다. 다시 시도해 주세요.",
    503: "GitLab 서비스를 일시적으로 사용할 수 없습니다.",
  };
  return {
    status,
    message:
      messages[status] ??
      (error instanceof Error
        ? error.message
        : "GitLab 정보를 불러오지 못했습니다."),
    requiresLogin: status === 401 || status === 409,
  };
}

export function useGitLabResource<T>(
  workspaceId: number | null,
  request: (workspaceId: number, signal: AbortSignal) => Promise<T>,
) {
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<GitLabResourceState<T>>({
    status: workspaceId === null ? "idle" : "loading",
    data: null,
    error: null,
  });

  useEffect(() => {
    if (workspaceId === null) return;
    const controller = new AbortController();
    void request(workspaceId, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) {
          setState({ status: "ready", data, error: null });
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        setState({ status: "error", data: null, error: describeError(error) });
      });
    return () => controller.abort();
  }, [attempt, request, workspaceId]);

  const retry = useCallback(() => {
    setState({ status: "loading", data: null, error: null });
    setAttempt((value) => value + 1);
  }, []);
  return { ...state, retry };
}

export const gitLabRequests = {
  myWork: getGitLabMyWork,
  mergeRequestFlow: getGitLabMergeRequestFlow,
  repository: getGitLabRepositoryView,
  currentUser: (_workspaceId: number, signal: AbortSignal) => getMe(signal),
};

export function useGitLabMergeRequestReview(
  workspaceId: number | null,
  mergeRequest: { iid: number; sha: string | null } | null,
) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{
    requestKey: string;
    state: GitLabResourceState<GitLabMergeRequestReview>;
  } | null>(null);
  const iid = mergeRequest?.iid ?? null;
  const sha = mergeRequest?.sha ?? null;
  const requestKey =
    workspaceId !== null && iid !== null && sha !== null
      ? `${workspaceId}:${iid}:${sha}:${attempt}`
      : null;

  useEffect(() => {
    if (workspaceId === null || iid === null || sha === null || requestKey === null) return;

    const controller = new AbortController();
    void getGitLabMergeRequestReview(workspaceId, iid, sha, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) {
          setResult({
            requestKey,
            state: { status: "ready", data, error: null },
          });
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        setResult({
          requestKey,
          state: {
            status: "error",
            data: null,
            error: describeError(error),
          },
        });
      });

    return () => controller.abort();
  }, [iid, requestKey, sha, workspaceId]);

  const retry = useCallback(() => setAttempt((value) => value + 1), []);
  const state: GitLabResourceState<GitLabMergeRequestReview> =
    requestKey === null
      ? { status: "idle", data: null, error: null }
      : result?.requestKey === requestKey
        ? result.state
        : { status: "loading", data: null, error: null };
  return { ...state, retry };
}
