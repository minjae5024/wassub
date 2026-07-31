export type GitLabPipelineStatus = "passed" | "failed" | "running";

const PIPELINE_LABELS: Record<GitLabPipelineStatus, string> = {
  passed: "성공",
  failed: "실패",
  running: "진행 중",
};

const PIPELINE_STYLES: Record<GitLabPipelineStatus, string> = {
  passed: "bg-success text-white",
  failed: "bg-danger text-white",
  running: "bg-highlight text-content",
};

export function GitLabPipelineStatusBadge({
  status,
}: {
  status: GitLabPipelineStatus;
}) {
  return (
    <span
      className={`inline-block shrink-0 border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${PIPELINE_STYLES[status]}`}
    >
      PIPELINE {PIPELINE_LABELS[status]}
    </span>
  );
}

export function getGitLabPipelineStatusLabel(status: GitLabPipelineStatus) {
  return PIPELINE_LABELS[status];
}
