export type WorkspaceEvent = {
  type: string;
  workspaceId: number;
  occurredAt: string;
  data: unknown;
};

export function parseWorkspaceEvent(serialized: string): WorkspaceEvent | null {
  let value: unknown;
  try {
    value = JSON.parse(serialized);
  } catch {
    return null;
  }

  if (!value || typeof value !== "object") return null;
  const event = value as Partial<WorkspaceEvent>;
  if (
    typeof event.type !== "string" ||
    typeof event.workspaceId !== "number" ||
    typeof event.occurredAt !== "string" ||
    !("data" in event)
  ) {
    return null;
  }

  return {
    type: event.type,
    workspaceId: event.workspaceId,
    occurredAt: event.occurredAt,
    data: event.data,
  };
}
