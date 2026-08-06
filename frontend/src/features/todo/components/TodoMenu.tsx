"use client";

import { useState } from "react";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { TodoModal } from "@/features/todo/components/TodoModal";

export function TodoMenu() {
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
        className="flex h-9 items-center gap-1.5 border-2 border-line bg-surface px-2.5 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
      >
        <TodoIcon />
        <span className="hidden sm:inline">To-Do</span>
      </button>
      {isOpen ? (
        <TodoModal workspaceId={workspaceId} onClose={() => setIsOpen(false)} />
      ) : null}
    </>
  );
}

function TodoIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4 shrink-0"
    >
      <path d="m3 6 2 2 3-3" />
      <path d="m3 13 2 2 3-3" />
      <path d="M13 6h8M13 14h8" />
    </svg>
  );
}
