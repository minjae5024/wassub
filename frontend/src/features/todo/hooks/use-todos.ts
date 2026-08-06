"use client";

import { useEffect, useState } from "react";
import { getTodos, type Todo } from "@/features/todo/api/todo-api";
import { getTodoErrorMessage } from "@/features/todo/model/todo-format";

export type TodoListState =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; todos: Todo[] };

/**
 * 할 일 목록을 로드한다. 실시간(SSE)은 쓰지 않는다 — 변경은 모달이 {@code mutate}로 로컬 반영하고,
 * 실패 시 {@code reload}로 서버 상태에 다시 맞춘다.
 */
export function useTodos(workspaceId: number, enabled: boolean) {
  const [state, setState] = useState<TodoListState>({ status: "loading" });
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    let active = true;

    async function loadOnce() {
      try {
        const todos = await getTodos(workspaceId, controller.signal);
        if (active) setState({ status: "ready", todos });
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") return;
        if (active) setState({ status: "error", message: getTodoErrorMessage(error) });
      }
    }

    void loadOnce();
    return () => {
      active = false;
      controller.abort();
    };
  }, [enabled, workspaceId, reloadKey]);

  /** 준비 상태일 때만 목록을 함수형으로 갱신한다(낙관적 반영). */
  function mutate(updater: (todos: Todo[]) => Todo[]) {
    setState((prev) =>
      prev.status === "ready" ? { status: "ready", todos: updater(prev.todos) } : prev,
    );
  }

  function reload() {
    setReloadKey((key) => key + 1);
  }

  return { state, mutate, reload };
}
