"use client";

import { useEffect, useRef, useState } from "react";
import {
  deletePoll,
  getPoll,
  votePoll,
  type PollDetail,
} from "@/features/poll/api/poll-api";
import {
  formatDeadline,
  getPollErrorMessage,
  votePercent,
} from "@/features/poll/model/poll-format";
import { isWorkspacePollEvent } from "@/features/poll/model/poll-sse-event";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";

type DetailState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; data: PollDetail };

type PollDetailViewProps = {
  workspaceId: number;
  pollId: number;
  onBack: () => void;
  onDeleted: () => void;
};

export function PollDetailView({
  workspaceId,
  pollId,
  onBack,
  onDeleted,
}: PollDetailViewProps) {
  const [state, setState] = useState<DetailState>({ status: "loading" });
  const [selected, setSelected] = useState<Set<number>>(new Set());
  const [actionError, setActionError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const selectionInitialized = useRef(false);
  const refreshRef = useRef<() => void>(() => {});

  useEffect(() => {
    const controller = new AbortController();
    let active = true;

    async function loadOnce() {
      try {
        const data = await getPoll(workspaceId, pollId, controller.signal);
        if (!active) return;
        setState({ status: "ready", data });
        // 첫 로드에서만 내 기존 선택으로 초기화한다(SSE 재조회가 진행 중 선택을 덮어쓰지 않게).
        if (!selectionInitialized.current) {
          setSelected(new Set(data.mySelectedOptionIds));
          selectionInitialized.current = true;
        }
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (active) setState({ status: "error", message: getPollErrorMessage(error) });
      }
    }

    refreshRef.current = () => void loadOnce();
    void loadOnce();
    return () => {
      active = false;
      controller.abort();
      refreshRef.current = () => {};
    };
  }, [workspaceId, pollId]);

  // 이 투표의 변경 이벤트면 집계를 즉시 재조회한다.
  useWorkspaceEvent("poll.updated", (event) => {
    if (isWorkspacePollEvent(event) && event.data.pollId === pollId) {
      refreshRef.current();
    }
  });

  const toggleOption = (multiSelect: boolean, optionId: number) => {
    setActionError(null);
    setSelected((prev) => {
      if (!multiSelect) return new Set([optionId]);
      const next = new Set(prev);
      if (next.has(optionId)) {
        next.delete(optionId);
      } else {
        next.add(optionId);
      }
      return next;
    });
  };

  const submitVote = async () => {
    if (submitting) return;
    if (selected.size === 0) {
      setActionError("한 개 이상 선택해주세요.");
      return;
    }
    setSubmitting(true);
    setActionError(null);
    try {
      const data = await votePoll(workspaceId, pollId, Array.from(selected));
      setState({ status: "ready", data });
      setSelected(new Set(data.mySelectedOptionIds));
    } catch (error) {
      setActionError(getPollErrorMessage(error));
    } finally {
      setSubmitting(false);
    }
  };

  const removePoll = async () => {
    if (submitting) return;
    if (!window.confirm("이 투표를 삭제할까요?")) return;
    setSubmitting(true);
    setActionError(null);
    try {
      await deletePoll(workspaceId, pollId);
      onDeleted();
    } catch (error) {
      setActionError(getPollErrorMessage(error));
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-4 p-5">
      <button
        type="button"
        onClick={onBack}
        className="inline-flex items-center gap-1 font-mono text-xs font-black text-content-muted hover:text-content"
      >
        ← 목록으로
      </button>

      {state.status === "loading" ? (
        <PollMessage title="투표를 불러오는 중입니다." />
      ) : state.status === "error" ? (
        <PollMessage title="투표를 표시할 수 없습니다." description={state.message} />
      ) : (
        <PollDetailBody
          data={state.data}
          selected={selected}
          submitting={submitting}
          actionError={actionError}
          onToggle={toggleOption}
          onVote={submitVote}
          onDelete={removePoll}
        />
      )}
    </div>
  );
}

function PollDetailBody({
  data,
  selected,
  submitting,
  actionError,
  onToggle,
  onVote,
  onDelete,
}: {
  data: PollDetail;
  selected: Set<number>;
  submitting: boolean;
  actionError: string | null;
  onToggle: (multiSelect: boolean, optionId: number) => void;
  onVote: () => void;
  onDelete: () => void;
}) {
  const totalVotes = data.options.reduce((sum, option) => sum + option.voteCount, 0);

  return (
    <div className="space-y-4">
      <div>
        <h3 className="font-mono text-base font-black text-content">{data.title}</h3>
        <p className="mt-1 flex flex-wrap gap-2 text-[11px] font-bold text-content-muted">
          <span>{data.closed ? "종료됨" : `마감 ${formatDeadline(data.closesAt)}`}</span>
          {data.multiSelect ? <span>· 복수 선택</span> : null}
          {data.anonymous ? <span>· 익명</span> : null}
        </p>
      </div>

      <ul className="space-y-2">
        {data.options.map((option) => {
          const percent = votePercent(option.voteCount, totalVotes);
          const isSelected = selected.has(option.optionId);
          return (
            <li
              key={option.optionId}
              className="relative overflow-hidden border-2 border-line bg-surface"
            >
              <span
                aria-hidden="true"
                className="absolute inset-y-0 left-0 bg-highlight/50"
                style={{ width: `${percent}%` }}
              />
              <label className="relative flex cursor-pointer items-center gap-3 px-3 py-2.5">
                <input
                  type={data.multiSelect ? "checkbox" : "radio"}
                  name={`poll-${data.id}`}
                  className="size-4 shrink-0 accent-current"
                  checked={isSelected}
                  disabled={data.closed || submitting}
                  onChange={() => onToggle(data.multiSelect, option.optionId)}
                />
                <span className="min-w-0 flex-1 text-sm font-bold text-content">
                  {option.content}
                  {!data.anonymous && option.voters.length > 0 ? (
                    <span className="mt-0.5 block truncate text-[11px] font-medium text-content-muted">
                      {option.voters.join(", ")}
                    </span>
                  ) : null}
                </span>
                <span className="shrink-0 font-mono text-xs font-black text-content">
                  {option.voteCount}표 · {percent}%
                </span>
              </label>
            </li>
          );
        })}
      </ul>

      {actionError ? (
        <p
          role="alert"
          className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
        >
          {actionError}
        </p>
      ) : null}

      <div className="flex items-center justify-between gap-2">
        <button
          type="button"
          onClick={onDelete}
          disabled={submitting}
          className="border-2 border-line bg-danger px-3 py-2 text-xs font-black text-white disabled:opacity-60"
        >
          삭제
        </button>
        {!data.closed ? (
          <button
            type="button"
            onClick={onVote}
            disabled={submitting}
            className="border-2 border-line bg-highlight px-5 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-40"
          >
            {submitting ? "처리 중..." : data.mySelectedOptionIds.length > 0 ? "투표 변경" : "투표하기"}
          </button>
        ) : (
          <span className="font-mono text-xs font-black text-content-muted">
            총 {totalVotes}표
          </span>
        )}
      </div>
    </div>
  );
}

function PollMessage({ title, description }: { title: string; description?: string }) {
  return (
    <div className="grid place-items-center border-2 border-dashed border-line-subtle bg-surface-subtle p-5 text-center">
      <div>
        <p className="text-sm font-black text-content">{title}</p>
        {description ? (
          <p className="mt-1 text-xs leading-5 text-content-muted">{description}</p>
        ) : null}
      </div>
    </div>
  );
}
