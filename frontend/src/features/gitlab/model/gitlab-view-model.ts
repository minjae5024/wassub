import type {
  GitLabMyWorkItem,
  GitLabMyWorkReason,
  GitLabTeamFlowItem,
} from "@/features/gitlab/api/gitlab-views-api";

export type GitLabMergeRequestStatus =
  | "review"
  | "merge"
  | "failed"
  | "inProgress";

export type GitLabMergeRequestView = {
  iid: number;
  id: string;
  title: string;
  webUrl: string;
  author: string;
  authorId: number | null;
  reviewers: string[];
  sourceBranch: string;
  targetBranch: string;
  userNotesCount: number;
  reason: GitLabMyWorkReason | null;
  sha: string | null;
  status: GitLabMergeRequestStatus;
  statusLabel: string;
  statusDescription: string;
  createdAt: string | null;
  updatedAt: string | null;
  staleFor24Hours: boolean;
  jiraKey: string | null;
  additionalJiraKeyCount: number;
};

const JIRA_ISSUE_KEY_PATTERN = /\b[A-Z][A-Z0-9]*-\d+\b/g;

const REASON_PRESENTATION: Record<
  GitLabMyWorkReason,
  {
    status: GitLabMergeRequestStatus;
    label: string;
    description: string;
  }
> = {
  CONFLICT: {
    status: "failed",
    label: "충돌 해결 필요",
    description: "브랜치 충돌을 해결해야 합니다.",
  },
  REPLY_NEEDED: {
    status: "review",
    label: "응답 필요",
    description: "리뷰 코멘트를 확인해 주세요.",
  },
  REVIEW_REQUESTED: {
    status: "review",
    label: "리뷰 대기 중",
    description: "사용자의 리뷰가 필요합니다.",
  },
  READY_TO_MERGE: {
    status: "merge",
    label: "머지 대기 중",
    description: "머지 가능한 상태입니다.",
  },
  IN_PROGRESS: {
    status: "inProgress",
    label: "확인 중",
    description: "GitLab이 머지 가능 여부를 확인하고 있습니다.",
  },
};

export function extractJiraIssueKeys(title: string) {
  return [...new Set(title.match(JIRA_ISSUE_KEY_PATTERN) ?? [])];
}

export function isAtLeast24HoursOld(createdAt: string | null, now = Date.now()) {
  if (createdAt === null) return false;
  const created = Date.parse(createdAt);
  return Number.isFinite(created) && now - created >= 24 * 60 * 60 * 1000;
}

export function toGitLabMergeRequestView(
  item: GitLabMyWorkItem,
  now = Date.now(),
): GitLabMergeRequestView {
  const jiraKeys = extractJiraIssueKeys(item.title);
  const presentation = REASON_PRESENTATION[item.reason];
  return {
    iid: item.iid,
    id: `!${item.iid}`,
    title: item.title,
    webUrl: item.webUrl,
    author: item.author.displayName || item.author.username,
    authorId: item.author.id,
    reviewers: item.reviewers.map(
      (reviewer) => reviewer.displayName || reviewer.username,
    ),
    sourceBranch: item.sourceBranch,
    targetBranch: item.targetBranch,
    userNotesCount: item.userNotesCount,
    reason: item.reason,
    sha: null,
    status: presentation.status,
    statusLabel: presentation.label,
    statusDescription: presentation.description,
    createdAt: item.createdAt,
    updatedAt: item.updatedAt,
    staleFor24Hours: isAtLeast24HoursOld(item.createdAt, now),
    jiraKey: jiraKeys[0] ?? null,
    additionalJiraKeyCount: Math.max(0, jiraKeys.length - 1),
  };
}

export function toGitLabTeamMergeRequestView(
  item: GitLabTeamFlowItem,
  now = Date.now(),
): GitLabMergeRequestView {
  const jiraKeys = extractJiraIssueKeys(item.title);
  const presentation = presentationForDetailedStatus(item.detailedMergeStatus);
  return {
    iid: item.iid,
    id: `!${item.iid}`,
    title: item.title,
    webUrl: item.webUrl,
    author: item.author
      ? item.author.displayName || item.author.username
      : "작성자 확인 불가",
    authorId: item.author?.id ?? null,
    reviewers: item.reviewers.map(
      (reviewer) => reviewer.displayName || reviewer.username,
    ),
    sourceBranch: item.sourceBranch,
    targetBranch: item.targetBranch,
    userNotesCount: item.userNotesCount,
    reason: null,
    sha: item.sha,
    status: presentation.status,
    statusLabel: presentation.label,
    statusDescription: presentation.description,
    createdAt: item.createdAt,
    updatedAt: item.updatedAt,
    staleFor24Hours: isAtLeast24HoursOld(item.createdAt, now),
    jiraKey: jiraKeys[0] ?? null,
    additionalJiraKeyCount: Math.max(0, jiraKeys.length - 1),
  };
}

function presentationForDetailedStatus(detailedStatus: string | null) {
  if (detailedStatus === "conflict") {
    return REASON_PRESENTATION.CONFLICT;
  }
  if (detailedStatus === "mergeable") {
    return REASON_PRESENTATION.READY_TO_MERGE;
  }
  return REASON_PRESENTATION.REVIEW_REQUESTED;
}

export function formatGitLabDateTime(value: string | null) {
  if (value === null) return "확인 불가";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "확인 불가";
  return new Intl.DateTimeFormat("ko-KR", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
}
