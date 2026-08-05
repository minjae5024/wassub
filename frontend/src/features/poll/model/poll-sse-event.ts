import type { WorkspaceEvent } from "@/features/workspace/model/workspace-event";

/** 백엔드 {@code PollUpdated}가 보내는 SSE 이벤트. `action`: created | voted | deleted. */
export type WorkspacePollEvent = WorkspaceEvent & {
  type: "poll.updated";
  data: { pollId: number; action: string };
};

export function isWorkspacePollEvent(
  event: WorkspaceEvent,
): event is WorkspacePollEvent {
  if (event.type !== "poll.updated") return false;
  if (!event.data || typeof event.data !== "object") return false;
  const data = event.data as Partial<WorkspacePollEvent["data"]>;
  return typeof data.pollId === "number" && typeof data.action === "string";
}
