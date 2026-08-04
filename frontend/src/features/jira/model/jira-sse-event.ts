import type { WorkspaceEvent } from "@/features/workspace/model/workspace-event";

export type JiraBoardUpdatedEvent = WorkspaceEvent & {
  type: "jira.board.updated";
  data: {
    boardId: number;
    action: string;
  };
};

export function isJiraBoardUpdatedEvent(
  event: WorkspaceEvent,
): event is JiraBoardUpdatedEvent {
  if (event.type !== "jira.board.updated") return false;
  if (!event.data || typeof event.data !== "object") return false;

  const data = event.data as Partial<JiraBoardUpdatedEvent["data"]>;
  return typeof data.boardId === "number" && typeof data.action === "string";
}
