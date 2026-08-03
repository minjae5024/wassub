import type { GitLabCiStatus } from "@/features/gitlab/api/gitlab-views-api";

export type GitLabPipelineStatus =
  | "success"
  | "failed"
  | "running"
  | "canceled"
  | "skipped"
  | "unknown"
  | "empty";

const PIPELINE_LABELS: Record<GitLabPipelineStatus, string> = {
  success: "성공",
  failed: "실패",
  running: "진행 중",
  canceled: "취소",
  skipped: "건너뜀",
  unknown: "확인 불가",
  empty: "대기 / 정보 없음",
};

const PIPELINE_STYLES: Record<GitLabPipelineStatus, string> = {
  success: "bg-success text-white",
  failed: "bg-danger text-white",
  running: "bg-highlight text-content",
  canceled: "bg-surface-subtle text-content-muted",
  skipped: "bg-surface-subtle text-content-muted",
  unknown: "bg-surface-subtle text-content-muted",
  empty: "bg-surface-subtle text-content-muted",
};

export function normalizeGitLabPipelineStatus(status: string): GitLabPipelineStatus {
  switch (status.toLowerCase()) {
    case "success":
      return "success";
    case "failed":
      return "failed";
    case "running":
    case "pending":
    case "created":
      return "running";
    case "canceled":
      return "canceled";
    case "skipped":
      return "skipped";
    default:
      return "unknown";
  }
}

export function getGitLabPipelineSummary(
  statuses: readonly GitLabCiStatus[],
): GitLabPipelineStatus {
  if (statuses.length === 0) return "empty";

  const normalized = statuses
    .filter(
      (status) =>
        !(status.allowFailure && status.status.toLowerCase() === "failed"),
    )
    .map((status) => normalizeGitLabPipelineStatus(status.status));
  const candidates = normalized.length > 0 ? normalized : ["skipped" as const];
  const priority: GitLabPipelineStatus[] = [
    "failed",
    "running",
    "canceled",
    "success",
    "skipped",
    "unknown",
  ];
  return priority.find((status) => candidates.includes(status)) ?? "unknown";
}

export function GitLabPipelineStatusBadge({
  status,
  prefix = "PIPELINE",
}: {
  status: GitLabPipelineStatus;
  prefix?: string;
}) {
  return (
    <span
      className={`inline-block shrink-0 border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${PIPELINE_STYLES[status]}`}
    >
      {prefix} {PIPELINE_LABELS[status]}
    </span>
  );
}

export function getGitLabPipelineStatusLabel(status: GitLabPipelineStatus) {
  return PIPELINE_LABELS[status];
}
