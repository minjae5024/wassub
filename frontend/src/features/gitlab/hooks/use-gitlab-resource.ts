"use client";

import { useCallback, useEffect, useRef, useState } from "react";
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
  const [refreshError, setRefreshError] = useState<string | null>(null);
  const hasReadyDataRef = useRef(false);
  const refreshInFlightRef = useRef<Promise<T | null> | null>(null);
  const pendingRefreshRef = useRef(false);
  const lifecycleControllerRef = useRef<AbortController | null>(null);

  useEffect(() => {
    if (workspaceId === null) return;
    const controller = new AbortController();
    lifecycleControllerRef.current = controller;
    void request(workspaceId, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) {
          hasReadyDataRef.current = true;
          setState({ status: "ready", data, error: null });
          setRefreshError(null);
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        hasReadyDataRef.current = false;
        setState({ status: "error", data: null, error: describeError(error) });
      });
    return () => {
      controller.abort();
      if (lifecycleControllerRef.current === controller) {
        lifecycleControllerRef.current = null;
      }
      refreshInFlightRef.current = null;
      pendingRefreshRef.current = false;
    };
  }, [attempt, request, workspaceId]);

  const retry = useCallback(() => {
    hasReadyDataRef.current = false;
    setState({ status: "loading", data: null, error: null });
    setAttempt((value) => value + 1);
  }, []);

  const refresh = useCallback(async (): Promise<T | null> => {
    if (workspaceId === null) return null;
    if (refreshInFlightRef.current) {
      pendingRefreshRef.current = true;
      return refreshInFlightRef.current;
    }

    const run = async (): Promise<T | null> => {
      let latest: T | null = null;
      do {
        pendingRefreshRef.current = false;
        const controller = lifecycleControllerRef.current;
        if (!controller || controller.signal.aborted) return latest;
        try {
          latest = await request(workspaceId, controller.signal);
          if (!controller.signal.aborted) {
            hasReadyDataRef.current = true;
            setState({ status: "ready", data: latest, error: null });
            setRefreshError(null);
          }
        } catch (error) {
          if (
            controller.signal.aborted ||
            (error instanceof DOMException && error.name === "AbortError")
          ) {
            return latest;
          }
          if (hasReadyDataRef.current) {
            setRefreshError("최신 GitLab 정보를 반영하지 못했습니다.");
          } else {
            setState({ status: "error", data: null, error: describeError(error) });
          }
        }
      } while (pendingRefreshRef.current);
      return latest;
    };

    const promise = run().finally(() => {
      refreshInFlightRef.current = null;
    });
    refreshInFlightRef.current = promise;
    return promise;
  }, [request, workspaceId]);

  return { ...state, retry, refresh, refreshError };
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
  const [refreshError, setRefreshError] = useState<string | null>(null);
  const backgroundRefreshRef = useRef(false);
  const [result, setResult] = useState<{
    requestKey: string;
    state: GitLabResourceState<GitLabMergeRequestReview>;
  } | null>(null);
  const iid = mergeRequest?.iid ?? null;
  const sha = mergeRequest?.sha ?? null;
  const requestKey =
    workspaceId !== null && iid !== null && sha !== null
      ? `${workspaceId}:${iid}:${sha}`
      : null;

  useEffect(() => {
    if (workspaceId === null || iid === null || sha === null || requestKey === null) return;

    const controller = new AbortController();
    const isBackgroundRefresh = backgroundRefreshRef.current;
    backgroundRefreshRef.current = false;
    void getGitLabMergeRequestReview(workspaceId, iid, sha, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) {
          setResult({
            requestKey,
            state: { status: "ready", data, error: null },
          });
          setRefreshError(null);
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        if (isBackgroundRefresh) {
          setRefreshError("최신 GitLab 정보를 반영하지 못했습니다.");
        } else {
          setResult({
            requestKey,
            state: {
              status: "error",
              data: null,
              error: describeError(error),
            },
          });
        }
      });

    return () => controller.abort();
  }, [attempt, iid, requestKey, sha, workspaceId]);

  const retry = useCallback(() => {
    setResult(null);
    setRefreshError(null);
    setAttempt((value) => value + 1);
  }, []);
  const refresh = useCallback(() => {
    backgroundRefreshRef.current = true;
    setAttempt((value) => value + 1);
  }, []);
  const state: GitLabResourceState<GitLabMergeRequestReview> =
    requestKey === null
      ? { status: "idle", data: null, error: null }
      : result?.requestKey === requestKey
        ? result.state
        : { status: "loading", data: null, error: null };
  return { ...state, retry, refresh, refreshError };
}
