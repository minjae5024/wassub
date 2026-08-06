import type { WorkspaceEvent } from "@/features/workspace/model/workspace-event";

type GitLabMergeRequestPayload = {
  projectId: number;
  mrIid: number;
  action: string;
};

type AiReviewCompletedPayload = {
  jobId: string;
  mrIid: number;
};

export type GitLabMergeRequestEvent = WorkspaceEvent & {
  type: "gitlab.merge_request";
  data: GitLabMergeRequestPayload;
};

export type GitLabNoteEvent = WorkspaceEvent & {
  type: "gitlab.note";
  data: GitLabMergeRequestPayload;
};

export type AiReviewCompletedEvent = WorkspaceEvent & {
  type: "ai.review.completed";
  data: AiReviewCompletedPayload;
};

function hasMergeRequestPayload(
  event: WorkspaceEvent,
): event is WorkspaceEvent & { data: GitLabMergeRequestPayload } {
  if (!event.data || typeof event.data !== "object") return false;
  const data = event.data as Partial<GitLabMergeRequestPayload>;
  return (
    typeof data.projectId === "number" &&
    Number.isFinite(data.projectId) &&
    typeof data.mrIid === "number" &&
    Number.isFinite(data.mrIid) &&
    typeof data.action === "string"
  );
}

export function isGitLabMergeRequestEvent(
  event: WorkspaceEvent,
): event is GitLabMergeRequestEvent {
  return event.type === "gitlab.merge_request" && hasMergeRequestPayload(event);
}

export function isGitLabNoteEvent(event: WorkspaceEvent): event is GitLabNoteEvent {
  return event.type === "gitlab.note" && hasMergeRequestPayload(event);
}

export function isAiReviewCompletedEvent(
  event: WorkspaceEvent,
): event is AiReviewCompletedEvent {
  if (event.type !== "ai.review.completed" || !event.data || typeof event.data !== "object") {
    return false;
  }
  const data = event.data as Partial<AiReviewCompletedPayload>;
  return (
    typeof data.jobId === "string" &&
    typeof data.mrIid === "number" &&
    Number.isFinite(data.mrIid)
  );
}
