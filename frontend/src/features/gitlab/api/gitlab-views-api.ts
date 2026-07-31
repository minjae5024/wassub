import { getJson } from "@/lib/api/http-client";

export const GITLAB_MY_WORK_REASONS = [
  "CONFLICT",
  "REPLY_NEEDED",
  "REVIEW_REQUESTED",
  "READY_TO_MERGE",
  "IN_PROGRESS",
] as const;

export type GitLabMyWorkReason = (typeof GITLAB_MY_WORK_REASONS)[number];

export type GitLabUser = {
  id: number;
  username: string;
  displayName: string;
  avatarUrl: string | null;
};

export type GitLabMyWorkItem = {
  reason: GitLabMyWorkReason;
  iid: number;
  title: string;
  webUrl: string;
  sourceBranch: string;
  targetBranch: string;
  author: GitLabUser;
  reviewers: GitLabUser[];
  userNotesCount: number;
  detailedMergeStatus: string;
  createdAt: string;
  updatedAt: string;
};

export type GitLabMyWork = {
  actionableCount: number;
  roles: { authored: number; reviewing: number };
  countsByReason: Record<GitLabMyWorkReason, number>;
  items: GitLabMyWorkItem[];
  openMergeRequestCount: number;
  openMergeRequestTotal: number | null;
  truncated: boolean;
};

export type GitLabMergeRequestFlow = {
  openCount: number;
  draftCount: number;
  conflictedCount: number;
  commentedCount: number;
  mergeableCount: number;
  reviewerAssignedCount: number;
  mergeReadyPercentage: number;
  bottlenecks: Array<{
    iid: number;
    title: string;
    webUrl: string;
    updatedAt: string;
  }>;
  openMergeRequestTotal: number | null;
  truncated: boolean;
};

export type GitLabRepositoryView = {
  project: {
    projectId: number;
    name: string;
    pathWithNamespace: string;
    description: string | null;
    defaultBranch: string;
    visibility: string;
    archived: boolean;
    lastActivityAt: string;
    webUrl: string;
  };
  repository: {
    branchCount: number;
    protectedBranchCount: number;
    mergedBranchCount: number;
    staleBranchCount: number;
    branches: unknown[];
    languages: unknown[];
    truncated: boolean;
  };
  settingsHealth: unknown[] | null;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function asRecord(value: unknown, field: string) {
  if (!isRecord(value)) throw new TypeError(`Invalid ${field}`);
  return value;
}

function asString(value: unknown, field: string) {
  if (typeof value !== "string") throw new TypeError(`Invalid ${field}`);
  return value;
}

function asNullableString(value: unknown, field: string) {
  if (value !== null && typeof value !== "string") {
    throw new TypeError(`Invalid ${field}`);
  }
  return value;
}

function asNumber(value: unknown, field: string) {
  if (typeof value !== "number" || !Number.isFinite(value)) {
    throw new TypeError(`Invalid ${field}`);
  }
  return value;
}

function asNullableNumber(value: unknown, field: string) {
  if (value !== null && (typeof value !== "number" || !Number.isFinite(value))) {
    throw new TypeError(`Invalid ${field}`);
  }
  return value;
}

function asBoolean(value: unknown, field: string) {
  if (typeof value !== "boolean") throw new TypeError(`Invalid ${field}`);
  return value;
}

function asArray<T>(
  value: unknown,
  field: string,
  parser: (item: unknown) => T,
) {
  if (!Array.isArray(value)) throw new TypeError(`Invalid ${field}`);
  return value.map(parser);
}

function asUrl(value: unknown, field: string) {
  const parsed = new URL(asString(value, field));
  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    throw new TypeError(`Invalid ${field}`);
  }
  return parsed.toString();
}

function parseUser(value: unknown): GitLabUser {
  const user = asRecord(value, "GitLab user");
  return {
    id: asNumber(user.id, "user.id"),
    username: asString(user.username, "user.username"),
    displayName: asString(user.displayName, "user.displayName"),
    avatarUrl: asNullableString(user.avatarUrl, "user.avatarUrl"),
  };
}

function parseReason(value: unknown): GitLabMyWorkReason {
  if (
    typeof value !== "string" ||
    !GITLAB_MY_WORK_REASONS.includes(value as GitLabMyWorkReason)
  ) {
    throw new TypeError("Invalid my-work reason");
  }
  return value as GitLabMyWorkReason;
}

function parseMyWorkItem(value: unknown): GitLabMyWorkItem {
  const item = asRecord(value, "my-work item");
  return {
    reason: parseReason(item.reason),
    iid: asNumber(item.iid, "item.iid"),
    title: asString(item.title, "item.title"),
    webUrl: asUrl(item.webUrl, "item.webUrl"),
    sourceBranch: asString(item.sourceBranch, "item.sourceBranch"),
    targetBranch: asString(item.targetBranch, "item.targetBranch"),
    author: parseUser(item.author),
    reviewers: asArray(item.reviewers, "item.reviewers", parseUser),
    userNotesCount: asNumber(item.userNotesCount, "item.userNotesCount"),
    detailedMergeStatus: asString(
      item.detailedMergeStatus,
      "item.detailedMergeStatus",
    ),
    createdAt: asString(item.createdAt, "item.createdAt"),
    updatedAt: asString(item.updatedAt, "item.updatedAt"),
  };
}

export function parseGitLabMyWork(value: unknown): GitLabMyWork {
  const data = asRecord(value, "GitLab my-work");
  const roles = asRecord(data.roles, "roles");
  const counts = asRecord(data.countsByReason, "countsByReason");
  return {
    actionableCount: asNumber(data.actionableCount, "actionableCount"),
    roles: {
      authored: asNumber(roles.authored, "roles.authored"),
      reviewing: asNumber(roles.reviewing, "roles.reviewing"),
    },
    countsByReason: Object.fromEntries(
      GITLAB_MY_WORK_REASONS.map((reason) => [
        reason,
        asNumber(counts[reason], `countsByReason.${reason}`),
      ]),
    ) as Record<GitLabMyWorkReason, number>,
    items: asArray(data.items, "items", parseMyWorkItem),
    openMergeRequestCount: asNumber(
      data.openMergeRequestCount,
      "openMergeRequestCount",
    ),
    openMergeRequestTotal: asNullableNumber(
      data.openMergeRequestTotal,
      "openMergeRequestTotal",
    ),
    truncated: asBoolean(data.truncated, "truncated"),
  };
}

function parseBottleneck(value: unknown) {
  const item = asRecord(value, "bottleneck");
  return {
    iid: asNumber(item.iid, "bottleneck.iid"),
    title: asString(item.title, "bottleneck.title"),
    webUrl: asUrl(item.webUrl, "bottleneck.webUrl"),
    updatedAt: asString(item.updatedAt, "bottleneck.updatedAt"),
  };
}

export function parseGitLabMergeRequestFlow(
  value: unknown,
): GitLabMergeRequestFlow {
  const data = asRecord(value, "GitLab merge-request flow");
  return {
    openCount: asNumber(data.openCount, "openCount"),
    draftCount: asNumber(data.draftCount, "draftCount"),
    conflictedCount: asNumber(data.conflictedCount, "conflictedCount"),
    commentedCount: asNumber(data.commentedCount, "commentedCount"),
    mergeableCount: asNumber(data.mergeableCount, "mergeableCount"),
    reviewerAssignedCount: asNumber(
      data.reviewerAssignedCount,
      "reviewerAssignedCount",
    ),
    mergeReadyPercentage: asNumber(
      data.mergeReadyPercentage,
      "mergeReadyPercentage",
    ),
    bottlenecks: asArray(data.bottlenecks, "bottlenecks", parseBottleneck),
    openMergeRequestTotal: asNullableNumber(
      data.openMergeRequestTotal,
      "openMergeRequestTotal",
    ),
    truncated: asBoolean(data.truncated, "truncated"),
  };
}

export function parseGitLabRepositoryView(
  value: unknown,
): GitLabRepositoryView {
  const data = asRecord(value, "GitLab repository view");
  const project = asRecord(data.project, "project");
  const repository = asRecord(data.repository, "repository");
  if (!Array.isArray(repository.branches) || !Array.isArray(repository.languages)) {
    throw new TypeError("Invalid repository lists");
  }
  if (data.settingsHealth !== null && !Array.isArray(data.settingsHealth)) {
    throw new TypeError("Invalid settingsHealth");
  }
  return {
    project: {
      projectId: asNumber(project.projectId, "project.projectId"),
      name: asString(project.name, "project.name"),
      pathWithNamespace: asString(
        project.pathWithNamespace,
        "project.pathWithNamespace",
      ),
      description: asNullableString(project.description, "project.description"),
      defaultBranch: asString(project.defaultBranch, "project.defaultBranch"),
      visibility: asString(project.visibility, "project.visibility"),
      archived: asBoolean(project.archived, "project.archived"),
      lastActivityAt: asString(
        project.lastActivityAt,
        "project.lastActivityAt",
      ),
      webUrl: asUrl(project.webUrl, "project.webUrl"),
    },
    repository: {
      branchCount: asNumber(repository.branchCount, "repository.branchCount"),
      protectedBranchCount: asNumber(
        repository.protectedBranchCount,
        "repository.protectedBranchCount",
      ),
      mergedBranchCount: asNumber(
        repository.mergedBranchCount,
        "repository.mergedBranchCount",
      ),
      staleBranchCount: asNumber(
        repository.staleBranchCount,
        "repository.staleBranchCount",
      ),
      branches: repository.branches,
      languages: repository.languages,
      truncated: asBoolean(repository.truncated, "repository.truncated"),
    },
    settingsHealth: data.settingsHealth,
  };
}

async function getView<T>(
  workspaceId: number,
  view: string,
  parser: (value: unknown) => T,
  signal?: AbortSignal,
) {
  const response = await getJson(
    `/api/workspaces/${workspaceId}/gitlab/views/${view}`,
    parser,
    { signal },
  );
  return response.data;
}

export function getGitLabMyWork(workspaceId: number, signal?: AbortSignal) {
  return getView(workspaceId, "my-work", parseGitLabMyWork, signal);
}

export function getGitLabMergeRequestFlow(
  workspaceId: number,
  signal?: AbortSignal,
) {
  return getView(
    workspaceId,
    "merge-requests",
    parseGitLabMergeRequestFlow,
    signal,
  );
}

export function getGitLabRepositoryView(
  workspaceId: number,
  signal?: AbortSignal,
) {
  return getView(
    workspaceId,
    "repository",
    parseGitLabRepositoryView,
    signal,
  );
}
