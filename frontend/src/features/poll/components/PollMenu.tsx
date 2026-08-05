"use client";

import { useState } from "react";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { PollModal } from "@/features/poll/components/PollModal";

export function PollMenu() {
  const activeWorkspace = useActiveWorkspace();
  const [isOpen, setIsOpen] = useState(false);

  if (activeWorkspace.status !== "ready") {
    return null;
  }
  const workspaceId = activeWorkspace.workspace.workspaceId;

  return (
    <>
      <button
        type="button"
        onClick={() => setIsOpen(true)}
        aria-haspopup="dialog"
        aria-expanded={isOpen}
        className="flex h-9 items-center gap-1.5 border-2 border-line bg-highlight px-2.5 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
      >
        <VoteIcon />
        <span className="hidden sm:inline">투표</span>
      </button>
      {isOpen ? (
        <PollModal workspaceId={workspaceId} onClose={() => setIsOpen(false)} />
      ) : null}
    </>
  );
}

function VoteIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4 shrink-0"
    >
      <path d="m9 11 3 3L22 4" />
      <path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11" />
    </svg>
  );
}
