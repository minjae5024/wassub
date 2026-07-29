import { getJson, postJson, postWithoutBody } from "@/lib/api/http-client";

export type WorkspaceAccessStatus =
  | "JOINED"
  | "JOIN_AVAILABLE"
  | "PROJECT_OWNER_CONNECTION_PENDING"
  | "NO_GITLAB_PROJECT";

export type WorkspaceSummary = {
  workspaceId: number;
  name: string;
  role: string | null;
  readonly: boolean;
};

export type WorkspaceAccess = {
  status: WorkspaceAccessStatus;
  workspaces: WorkspaceSummary[];
};

export type GitLabProjectCandidate = {
  projectId: number;
  projectName: string;
  namespaceId: number;
  namespacePath: string;
  lastActivityAt: string;
  score: number;
};

const ACCESS_STATUSES: WorkspaceAccessStatus[] = [
  "JOINED",
  "JOIN_AVAILABLE",
  "PROJECT_OWNER_CONNECTION_PENDING",
  "NO_GITLAB_PROJECT",
];

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function parseWorkspaceSummary(value: unknown): WorkspaceSummary {
  if (!isRecord(value)) {
    throw new TypeError("Invalid workspace summary");
  }

  if (
    typeof value.workspaceId !== "number" ||
    typeof value.name !== "string" ||
    (value.role !== null && typeof value.role !== "string") ||
    typeof value.readonly !== "boolean"
  ) {
    throw new TypeError("Invalid workspace summary");
  }

  return {
    workspaceId: value.workspaceId,
    name: value.name,
    role: value.role,
    readonly: value.readonly,
  };
}

function parseWorkspaceAccess(value: unknown): WorkspaceAccess {
  if (
    !isRecord(value) ||
    typeof value.status !== "string" ||
    !ACCESS_STATUSES.includes(value.status as WorkspaceAccessStatus) ||
    !Array.isArray(value.workspaces)
  ) {
    throw new TypeError("Invalid workspace access response");
  }

  return {
    status: value.status as WorkspaceAccessStatus,
    workspaces: value.workspaces.map(parseWorkspaceSummary),
  };
}

function parseProjectCandidate(value: unknown): GitLabProjectCandidate {
  if (
    !isRecord(value) ||
    typeof value.projectId !== "number" ||
    typeof value.projectName !== "string" ||
    typeof value.namespaceId !== "number" ||
    typeof value.namespacePath !== "string" ||
    typeof value.lastActivityAt !== "string" ||
    typeof value.score !== "number"
  ) {
    throw new TypeError("Invalid project candidate");
  }

  return {
    projectId: value.projectId,
    projectName: value.projectName,
    namespaceId: value.namespaceId,
    namespacePath: value.namespacePath,
    lastActivityAt: value.lastActivityAt,
    score: value.score,
  };
}

function parseProjectCandidates(value: unknown) {
  if (!Array.isArray(value)) {
    throw new TypeError("Invalid project candidates response");
  }
  return value.map(parseProjectCandidate);
}

function parseMutationResult(value: unknown) {
  if (!isRecord(value) || typeof value.workspaceId !== "number") {
    throw new TypeError("Invalid workspace mutation response");
  }
  return value.workspaceId;
}

export async function getWorkspaceAccess() {
  const response = await getJson(
    "/api/workspaces/access",
    parseWorkspaceAccess,
  );
  return response.data;
}

export async function getSetupProjects(setupTicket: string) {
  const ticket = encodeURIComponent(setupTicket);
  const response = await getJson(
    `/api/workspaces/setup/projects?ticket=${ticket}`,
    parseProjectCandidates,
  );
  return response.data;
}

export async function createWorkspace(
  projectId: number,
  setupTicket: string,
) {
  const response = await postJson(
    "/api/workspaces",
    { projectId, setupTicket },
    parseMutationResult,
  );
  return response.data;
}

export async function joinWorkspace(workspaceId: number) {
  const response = await postWithoutBody(
    `/api/workspaces/${workspaceId}/join`,
    parseMutationResult,
  );
  return response.data;
}
