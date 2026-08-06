"use client";

import { useEffect, useRef, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import {
  createTodo,
  deleteTodo,
  updateTodo,
  type Todo,
} from "@/features/todo/api/todo-api";
import { useTodos } from "@/features/todo/hooks/use-todos";
import { formatDday, getTodoErrorMessage, isOverdue } from "@/features/todo/model/todo-format";

type TodoModalProps = {
  workspaceId: number;
  onClose: () => void;
};

export function TodoModal({ workspaceId, onClose }: TodoModalProps) {
  const dialogRef = useRef<HTMLDivElement>(null);
  const { state, mutate, reload } = useTodos(workspaceId, true);
  const [content, setContent] = useState("");
  const [dueDate, setDueDate] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);

  useEffect(() => {
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    dialogRef.current?.querySelector<HTMLElement>("[data-modal-autofocus]")?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") onClose();
    }
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [onClose]);

  const add = async (event: FormEvent) => {
    event.preventDefault();
    const trimmed = content.trim();
    if (!trimmed) {
      setError("할 일 내용을 입력해주세요.");
      return;
    }
    if (adding) return;
    setAdding(true);
    setError(null);
    try {
      const created = await createTodo(workspaceId, {
        content: trimmed,
        dueDate: dueDate || null,
      });
      mutate((todos) => [...todos, created]);
      setContent("");
      setDueDate("");
    } catch (cause) {
      setError(getTodoErrorMessage(cause));
    } finally {
      setAdding(false);
    }
  };

  const toggle = async (todo: Todo) => {
    setError(null);
    mutate((todos) =>
      todos.map((item) => (item.id === todo.id ? { ...item, done: !item.done } : item)),
    );
    try {
      await updateTodo(workspaceId, todo.id, {
        content: todo.content,
        dueDate: todo.dueDate,
        done: !todo.done,
      });
    } catch (cause) {
      setError(getTodoErrorMessage(cause));
      reload();
    }
  };

  const remove = async (todo: Todo) => {
    setError(null);
    mutate((todos) => todos.filter((item) => item.id !== todo.id));
    try {
      await deleteTodo(workspaceId, todo.id);
    } catch (cause) {
      setError(getTodoErrorMessage(cause));
      reload();
    }
  };

  const saveEdit = async (todo: Todo, nextContent: string, nextDueDate: string) => {
    const trimmed = nextContent.trim();
    if (!trimmed) {
      setError("할 일 내용을 입력해주세요.");
      return false;
    }
    setError(null);
    mutate((todos) =>
      todos.map((item) =>
        item.id === todo.id ? { ...item, content: trimmed, dueDate: nextDueDate || null } : item,
      ),
    );
    try {
      // 완료 상태는 유지하고 내용·마감일만 바꾼다.
      await updateTodo(workspaceId, todo.id, {
        content: trimmed,
        dueDate: nextDueDate || null,
        done: todo.done,
      });
      return true;
    } catch (cause) {
      setError(getTodoErrorMessage(cause));
      reload();
      return false;
    }
  };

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
        aria-labelledby="todo-modal-title"
        tabIndex={-1}
        className="w-full max-w-md border-2 border-line bg-canvas shadow-[8px_8px_0_var(--theme-highlight)] outline-none"
      >
        <header className="flex items-center justify-between gap-4 border-b-2 border-line bg-surface px-5 py-4">
          <h2 id="todo-modal-title" className="font-mono text-lg font-black">
            To-Do
          </h2>
          <button
            type="button"
            aria-label="할 일 화면 닫기"
            onClick={onClose}
            className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-lg font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ×
          </button>
        </header>

        <div className="max-h-[70vh] space-y-4 overflow-y-auto p-5">
          {state.status === "loading" ? (
            <p role="status" className="py-6 text-center text-xs text-content-muted">
              할 일을 불러오는 중입니다...
            </p>
          ) : state.status === "error" ? (
            <p
              role="alert"
              className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
            >
              {state.message}
            </p>
          ) : (
            <TodoList
              todos={state.todos}
              onToggle={toggle}
              onRemove={remove}
              onSave={saveEdit}
            />
          )}

          {error ? (
            <p
              role="alert"
              className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
            >
              {error}
            </p>
          ) : null}

          <form onSubmit={add} className="flex flex-wrap items-center gap-2 border-t-2 border-line pt-4">
            <input
              data-modal-autofocus
              value={content}
              onChange={(event) => setContent(event.target.value)}
              maxLength={500}
              placeholder="할 일 추가..."
              className="min-w-40 flex-1 border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
            />
            <input
              type="date"
              value={dueDate}
              aria-label="마감일(선택)"
              onChange={(event) => setDueDate(event.target.value)}
              className="border-2 border-line bg-surface px-2 py-2 text-sm outline-none focus:border-accent"
            />
            <button
              type="submit"
              disabled={adding}
              className="border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-40"
            >
              추가
            </button>
          </form>
        </div>
      </div>
    </div>,
    document.body,
  );
}

function TodoList({
  todos,
  onToggle,
  onRemove,
  onSave,
}: {
  todos: Todo[];
  onToggle: (todo: Todo) => void;
  onRemove: (todo: Todo) => void;
  onSave: (todo: Todo, content: string, dueDate: string) => Promise<boolean>;
}) {
  if (todos.length === 0) {
    return (
      <p className="border-2 border-dashed border-line-subtle bg-surface-subtle px-3 py-6 text-center text-xs text-content-muted">
        할 일이 없습니다. 아래에서 추가해보세요.
      </p>
    );
  }
  // 완료 항목은 아래로 내린다(같은 그룹 내 순서는 유지 — JS sort는 안정 정렬).
  const ordered = [...todos].sort((a, b) => Number(a.done) - Number(b.done));

  return (
    <ul className="space-y-2">
      {ordered.map((todo) => (
        <TodoRow
          key={todo.id}
          todo={todo}
          onToggle={onToggle}
          onRemove={onRemove}
          onSave={onSave}
        />
      ))}
    </ul>
  );
}

function TodoRow({
  todo,
  onToggle,
  onRemove,
  onSave,
}: {
  todo: Todo;
  onToggle: (todo: Todo) => void;
  onRemove: (todo: Todo) => void;
  onSave: (todo: Todo, content: string, dueDate: string) => Promise<boolean>;
}) {
  const [editing, setEditing] = useState(false);
  const [draftContent, setDraftContent] = useState(todo.content);
  const [draftDueDate, setDraftDueDate] = useState(todo.dueDate ?? "");
  const [saving, setSaving] = useState(false);

  const startEdit = () => {
    setDraftContent(todo.content);
    setDraftDueDate(todo.dueDate ?? "");
    setEditing(true);
  };

  const save = async () => {
    if (saving) return;
    setSaving(true);
    const ok = await onSave(todo, draftContent, draftDueDate);
    setSaving(false);
    if (ok) setEditing(false);
  };

  if (editing) {
    return (
      <li className="flex flex-wrap items-center gap-2 border-2 border-line bg-surface px-3 py-2.5">
        <input
          autoFocus
          value={draftContent}
          onChange={(event) => setDraftContent(event.target.value)}
          maxLength={500}
          className="min-w-36 flex-1 border-2 border-line bg-canvas px-2 py-1.5 text-sm outline-none focus:border-accent"
        />
        <input
          type="date"
          value={draftDueDate}
          aria-label="마감일(선택)"
          onChange={(event) => setDraftDueDate(event.target.value)}
          className="border-2 border-line bg-canvas px-2 py-1.5 text-sm outline-none focus:border-accent"
        />
        <button
          type="button"
          onClick={save}
          disabled={saving}
          className="border-2 border-line bg-highlight px-3 py-1.5 text-xs font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-40"
        >
          저장
        </button>
        <button
          type="button"
          onClick={() => setEditing(false)}
          className="border-2 border-line bg-surface px-3 py-1.5 text-xs font-black"
        >
          취소
        </button>
      </li>
    );
  }

  return (
    <li
      className={`flex items-center gap-3 border-2 border-line px-3 py-2.5 ${
        todo.done ? "bg-surface-subtle opacity-60" : "bg-surface"
      }`}
    >
      <input
        type="checkbox"
        className="size-4 shrink-0 accent-current"
        checked={todo.done}
        aria-label={`${todo.content} 완료`}
        onChange={() => onToggle(todo)}
      />
      <span
        className={`min-w-0 flex-1 text-sm font-bold ${todo.done ? "text-content-muted line-through" : "text-content"}`}
      >
        {todo.content}
      </span>
      {todo.dueDate ? (
        <span
          className={`shrink-0 border-2 border-line px-1.5 py-0.5 font-mono text-[10px] font-black ${
            !todo.done && isOverdue(todo.dueDate)
              ? "bg-danger text-white"
              : "bg-surface-subtle text-content-muted"
          }`}
        >
          {formatDday(todo.dueDate)}
        </span>
      ) : null}
      <button
        type="button"
        aria-label={`${todo.content} 수정`}
        onClick={startEdit}
        className="grid size-7 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-xs font-black"
      >
        ✎
      </button>
      <button
        type="button"
        aria-label={`${todo.content} 삭제`}
        onClick={() => onRemove(todo)}
        className="grid size-7 shrink-0 place-items-center border-2 border-line bg-danger font-mono text-sm font-black text-white"
      >
        ×
      </button>
    </li>
  );
}
