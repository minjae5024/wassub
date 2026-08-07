"use client";

import { useState, type FormEvent } from "react";
import { createPoll } from "@/features/poll/api/poll-api";
import { getPollErrorMessage } from "@/features/poll/model/poll-format";

const MIN_OPTIONS = 2;
const MAX_OPTIONS = 10;

type PollCreateFormProps = {
  workspaceId: number;
  onCancel: () => void;
  onCreated: () => void;
};

function toLocalInputValue(date: Date) {
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function PollCreateForm({
  workspaceId,
  onCancel,
  onCreated,
}: PollCreateFormProps) {
  const [title, setTitle] = useState("");
  const [options, setOptions] = useState<string[]>(["", ""]);
  const [multiSelect, setMultiSelect] = useState(false);
  const [anonymous, setAnonymous] = useState(false);
  const [closesAt, setClosesAt] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const minDateTime = toLocalInputValue(new Date());

  const changeOption = (index: number, value: string) => {
    setOptions((prev) => prev.map((option, i) => (i === index ? value : option)));
  };

  const addOption = () => {
    setOptions((prev) => (prev.length >= MAX_OPTIONS ? prev : [...prev, ""]));
  };

  const removeOption = (index: number) => {
    setOptions((prev) =>
      prev.length <= MIN_OPTIONS ? prev : prev.filter((_, i) => i !== index),
    );
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (submitting) return;

    const trimmedTitle = title.trim();
    const trimmedOptions = options.map((option) => option.trim()).filter(Boolean);
    if (!trimmedTitle) {
      setError("투표 제목을 입력해주세요.");
      return;
    }
    if (trimmedOptions.length < MIN_OPTIONS) {
      setError("선택 항목을 2개 이상 입력해주세요.");
      return;
    }
    if (!closesAt) {
      setError("종료 시각을 선택해주세요.");
      return;
    }
    const closesAtDate = new Date(closesAt);
    if (Number.isNaN(closesAtDate.getTime()) || closesAtDate.getTime() <= Date.now()) {
      setError("종료 시각은 현재 이후여야 합니다.");
      return;
    }

    setSubmitting(true);
    setError(null);
    try {
      await createPoll(workspaceId, {
        title: trimmedTitle,
        options: trimmedOptions,
        multiSelect,
        anonymous,
        closesAt: closesAtDate.toISOString(),
      });
      onCreated();
    } catch (cause) {
      setError(getPollErrorMessage(cause));
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="space-y-4 p-5">
      <button
        type="button"
        onClick={onCancel}
        className="inline-flex items-center gap-1 font-mono text-xs font-black text-content-muted hover:text-content"
      >
        ← 목록으로
      </button>

      <label className="block">
        <span className="font-mono text-xs font-black">제목</span>
        <input
          data-modal-autofocus
          value={title}
          onChange={(event) => setTitle(event.target.value)}
          maxLength={200}
          placeholder="무엇을 정할까요?"
          className="mt-1 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
        />
      </label>

      <fieldset className="space-y-2">
        <legend className="font-mono text-xs font-black">선택 항목</legend>
        {options.map((option, index) => (
          <div key={index} className="flex items-center gap-2">
            <input
              value={option}
              onChange={(event) => changeOption(index, event.target.value)}
              maxLength={100}
              placeholder={`항목 ${index + 1}`}
              className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
            />
            <button
              type="button"
              onClick={() => removeOption(index)}
              disabled={options.length <= MIN_OPTIONS}
              aria-label={`항목 ${index + 1} 삭제`}
              className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-sm font-black disabled:opacity-30"
            >
              ×
            </button>
          </div>
        ))}
        <button
          type="button"
          onClick={addOption}
          disabled={options.length >= MAX_OPTIONS}
          className="w-full border-2 border-dashed border-line-subtle bg-surface-subtle px-3 py-2 text-xs font-black text-content-muted disabled:opacity-40"
        >
          + 선택 항목 추가
        </button>
      </fieldset>

      <div className="flex flex-wrap gap-4">
        <label className="flex items-center gap-2 font-mono text-xs font-black">
          <input
            type="checkbox"
            className="size-4 accent-current"
            checked={multiSelect}
            onChange={(event) => setMultiSelect(event.target.checked)}
          />
          복수 선택
        </label>
        <label className="flex items-center gap-2 font-mono text-xs font-black">
          <input
            type="checkbox"
            className="size-4 accent-current"
            checked={anonymous}
            onChange={(event) => setAnonymous(event.target.checked)}
          />
          익명 투표
        </label>
      </div>

      <label className="block">
        <span className="font-mono text-xs font-black">종료 시각</span>
        <input
          type="datetime-local"
          value={closesAt}
          min={minDateTime}
          onChange={(event) => setClosesAt(event.target.value)}
          className="mt-1 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
        />
      </label>

      {error ? (
        <p
          role="alert"
          className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
        >
          {error}
        </p>
      ) : null}

      <div className="flex items-center justify-end gap-2">
        <button
          type="button"
          onClick={onCancel}
          className="border-2 border-line bg-surface px-4 py-2 text-sm font-black"
        >
          취소
        </button>
        <button
          type="submit"
          disabled={submitting}
          className="border-2 border-line bg-highlight px-5 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-40"
        >
          {submitting ? "생성 중..." : "투표 생성"}
        </button>
      </div>
    </form>
  );
}
