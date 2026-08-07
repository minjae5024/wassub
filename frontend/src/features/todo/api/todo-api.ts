import { deleteJson, getJson, patchJson, postJson } from "@/lib/api/http-client";

export type Todo = {
  id: number;
  content: string;
  done: boolean;
  dueDate: string | null;
  sortOrder: number;
};

export type TodoInput = {
  content: string;
  dueDate: string | null;
};

export type TodoUpdateInput = {
  content: string;
  dueDate: string | null;
  done: boolean;
};

function asRecord(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new TypeError("Expected object");
  }
  return value as Record<string, unknown>;
}

function asString(value: unknown): string {
  if (typeof value !== "string") throw new TypeError("Expected string");
  return value;
}

function asNumber(value: unknown): number {
  if (typeof value !== "number") throw new TypeError("Expected number");
  return value;
}

function asBoolean(value: unknown): boolean {
  if (typeof value !== "boolean") throw new TypeError("Expected boolean");
  return value;
}

function parseTodo(value: unknown): Todo {
  const todo = asRecord(value);
  return {
    id: asNumber(todo.id),
    content: asString(todo.content),
    done: asBoolean(todo.done),
    dueDate: todo.dueDate === null || todo.dueDate === undefined ? null : asString(todo.dueDate),
    sortOrder: asNumber(todo.sortOrder),
  };
}

function parseTodos(value: unknown): Todo[] {
  if (!Array.isArray(value)) throw new TypeError("Expected todo list");
  return value.map(parseTodo);
}

function parseEmpty(value: unknown): null {
  if (value !== null && value !== undefined) {
    throw new TypeError("Invalid todo deletion response");
  }
  return null;
}

function basePath(workspaceId: number) {
  return `/api/workspaces/${workspaceId}/todos`;
}

export async function getTodos(workspaceId: number, signal?: AbortSignal) {
  const response = await getJson(basePath(workspaceId), parseTodos, { signal });
  return response.data;
}

export async function createTodo(workspaceId: number, input: TodoInput) {
  const response = await postJson(basePath(workspaceId), input, parseTodo);
  return response.data;
}

export async function updateTodo(
  workspaceId: number,
  todoId: number,
  input: TodoUpdateInput,
) {
  const response = await patchJson(
    `${basePath(workspaceId)}/${todoId}`,
    input,
    parseTodo,
  );
  return response.data;
}

export async function deleteTodo(workspaceId: number, todoId: number) {
  const response = await deleteJson(`${basePath(workspaceId)}/${todoId}`, parseEmpty);
  return response.data;
}
