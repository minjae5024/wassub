"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { JenkinsJobList } from "@/features/jenkins/components/JenkinsJobList";
import { useJenkinsJobs } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

export function JenkinsMenu() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId =
    activeWorkspace.status === "ready"
      ? activeWorkspace.workspace.workspaceId
      : null;
  const [isOpen, setIsOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);
  const { state, reload } = useJenkinsJobs(workspaceId, isOpen);

  useEffect(() => {
    if (!isOpen) return;
    const close = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setIsOpen(false);
    };
    document.addEventListener("mousedown", close);
    return () => document.removeEventListener("mousedown", close);
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const close = (event: KeyboardEvent) => {
      if (event.key === "Escape") setIsOpen(false);
    };
    document.addEventListener("keydown", close);
    return () => document.removeEventListener("keydown", close);
  }, [isOpen]);

  if (activeWorkspace.status !== "ready") {
    return null;
  }

  return (
    <div ref={menuRef} className="relative">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={isOpen}
        onClick={() => setIsOpen((open) => !open)}
        className="flex h-9 items-center gap-1.5 border-2 border-line bg-highlight px-2.5 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
      >
        <JenkinsIcon />
        <span className="hidden sm:inline">Jenkins</span>
        <ChevronIcon />
      </button>

      {isOpen ? (
        <div
          role="menu"
          aria-label="Jenkins 빌드"
          className="absolute left-0 top-full z-50 mt-2 w-[min(22rem,calc(100vw-2rem))] border-2 border-line bg-surface p-3 shadow-[5px_5px_0_var(--theme-line)]"
        >
          <div className="flex items-center justify-between gap-3 border-b-2 border-line pb-2">
            <strong className="font-mono text-xs font-black">Jenkins 빌드</strong>
            {state.status === "ready" && state.connected ? (
              <span className="font-mono text-[9px] text-content-subtle">
                {state.jobs.length}개 job
              </span>
            ) : null}
          </div>

          {state.status === "loading" ? (
            <p role="status" className="py-6 text-center text-xs text-content-muted">
              Jenkins 정보를 불러오는 중...
            </p>
          ) : null}

          {state.status === "error" ? (
            <div className="py-5 text-center">
              <p role="alert" className="text-xs font-bold text-danger-content">
                {state.message}
              </p>
              <button
                type="button"
                onClick={reload}
                className="mt-3 border-2 border-line px-3 py-1 font-mono text-[10px] font-black"
              >
                다시 시도
              </button>
            </div>
          ) : null}

          {state.status === "ready" && !state.connected ? (
            <div className="py-5 text-center">
              <p className="text-xs text-content-muted">
                설정에서 젠킨스 연동을 진행해 주세요.
              </p>
              <Link
                href="/settings/integrations/jenkins"
                onClick={() => setIsOpen(false)}
                className="mt-3 inline-block border-2 border-line bg-highlight px-3 py-1 font-mono text-[10px] font-black hover:bg-accent-bright focus-visible:outline-2 focus-visible:outline-accent"
              >
                설정으로 이동
              </Link>
            </div>
          ) : null}

          {state.status === "ready" && state.connected && state.jobs.length === 0 ? (
            <p className="py-6 text-center text-xs text-content-muted">
              웹훅이 주입된 job이 없습니다. 설정에서 job을 선택해 주입해 주세요.
            </p>
          ) : null}

          {state.status === "ready" && state.jobs.length > 0 ? (
            <JenkinsJobList
              workspaceId={activeWorkspace.workspace.workspaceId}
              jobs={state.jobs}
            />
          ) : null}
        </div>
      ) : null}
    </div>
  );
}

function JenkinsIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4 shrink-0"
    >
      <path d="M3 17h4l3-9 4 12 3-8h4" />
    </svg>
  );
}

function ChevronIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-3 shrink-0"
    >
      <path d="m7 10 5 5 5-5" />
    </svg>
  );
}
