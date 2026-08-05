"use client";

import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { PollSummary } from "@/features/poll/api/poll-api";
import { usePolls, type PollListState } from "@/features/poll/hooks/use-polls";
import { formatDeadline } from "@/features/poll/model/poll-format";
import { PollCreateForm } from "@/features/poll/components/PollCreateForm";
import { PollDetailView } from "@/features/poll/components/PollDetailView";

type View =
  | { mode: "list" }
  | { mode: "detail"; pollId: number }
  | { mode: "create" };

type PollModalProps = {
  workspaceId: number;
  onClose: () => void;
};

export function PollModal({ workspaceId, onClose }: PollModalProps) {
  const [view, setView] = useState<View>({ mode: "list" });
  const dialogRef = useRef<HTMLDivElement>(null);
  const { state } = usePolls(workspaceId, view.mode === "list");

  useEffect(() => {
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    dialogRef.current
      ?.querySelector<HTMLElement>("[data-modal-autofocus]")
      ?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") onClose();
    }
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [onClose]);

  const title =
    view.mode === "create" ? "투표 생성" : view.mode === "detail" ? "투표" : "팀 투표";

  return createPortal(
    <div
      className="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-overlay p-4"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="poll-modal-title"
        tabIndex={-1}
        className="w-full max-w-lg border-2 border-line bg-canvas shadow-[8px_8px_0_var(--theme-highlight)] outline-none"
      >
        <header className="flex items-center justify-between gap-4 border-b-2 border-line bg-surface px-5 py-4">
          <h2 id="poll-modal-title" className="font-mono text-lg font-black">
            {title}
          </h2>
          <button
            type="button"
            aria-label="투표 화면 닫기"
            onClick={onClose}
            className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-lg font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ×
          </button>
        </header>

        <div className="max-h-[70vh] overflow-y-auto">
          {view.mode === "create" ? (
            <PollCreateForm
              workspaceId={workspaceId}
              onCancel={() => setView({ mode: "list" })}
              onCreated={() => setView({ mode: "list" })}
            />
          ) : view.mode === "detail" ? (
            <PollDetailView
              workspaceId={workspaceId}
              pollId={view.pollId}
              onBack={() => setView({ mode: "list" })}
              onDeleted={() => setView({ mode: "list" })}
            />
          ) : (
            <PollListView
              state={state}
              onSelect={(pollId) => setView({ mode: "detail", pollId })}
              onCreate={() => setView({ mode: "create" })}
            />
          )}
        </div>
      </div>
    </div>,
    document.body,
  );
}

function PollListView({
  state,
  onSelect,
  onCreate,
}: {
  state: PollListState;
  onSelect: (pollId: number) => void;
  onCreate: () => void;
}) {
  return (
    <div className="space-y-5 p-5">
      {state.status === "loading" ? (
        <p role="status" className="py-6 text-center text-xs text-content-muted">
          투표를 불러오는 중입니다...
        </p>
      ) : state.status === "error" ? (
        <p
          role="alert"
          className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
        >
          {state.message}
        </p>
      ) : (
        <>
          <PollSection
            heading="투표 결과"
            emptyText="종료된 투표가 없습니다."
            polls={state.data.results}
            onSelect={onSelect}
          />
          <PollSection
            heading="진행 중"
            emptyText="진행 중인 투표가 없습니다."
            polls={state.data.ongoing}
            onSelect={onSelect}
          />
        </>
      )}

      <button
        type="button"
        onClick={onCreate}
        className="w-full border-2 border-line bg-highlight px-4 py-2.5 text-sm font-black shadow-[2px_2px_0_var(--theme-line)]"
      >
        투표 생성
      </button>
    </div>
  );
}

function PollSection({
  heading,
  emptyText,
  polls,
  onSelect,
}: {
  heading: string;
  emptyText: string;
  polls: PollSummary[];
  onSelect: (pollId: number) => void;
}) {
  return (
    <section className="space-y-2">
      <h3 className="font-mono text-xs font-black text-content-muted">{heading}</h3>
      {polls.length === 0 ? (
        <p className="border-2 border-dashed border-line-subtle bg-surface-subtle px-3 py-4 text-center text-xs text-content-muted">
          {emptyText}
        </p>
      ) : (
        <ul className="space-y-2">
          {polls.map((poll) => (
            <li key={poll.id}>
              <button
                type="button"
                onClick={() => onSelect(poll.id)}
                className="flex w-full items-center justify-between gap-3 border-2 border-line bg-surface px-3 py-2.5 text-left shadow-[2px_2px_0_var(--theme-line)] hover:bg-highlight/40"
              >
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-black text-content">
                    {poll.title}
                  </span>
                  <span className="mt-0.5 block text-[11px] font-bold text-content-muted">
                    {poll.closed ? "종료됨" : `마감 ${formatDeadline(poll.closesAt)}`} · 참여 {poll.participantCount}명
                  </span>
                </span>
                {poll.myVoted ? (
                  <span className="shrink-0 border-2 border-line bg-highlight px-2 py-0.5 font-mono text-[10px] font-black">
                    참여함
                  </span>
                ) : null}
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
