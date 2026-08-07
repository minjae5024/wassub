import { deleteWithoutBody, getJson, postJson } from "@/lib/api/http-client";

export type JiraStatusCategory = "new" | "indeterminate" | "done";
export type JiraAvailability = "blocked" | "waiting" | "ready";
export type JiraDependencyRelation = "blocking" | "reference" | "required";

export type JiraConnectionResponse = {
  connected: boolean;
  connectedAt: string | null;
  siteUrl: string | null;
};

export type JiraBoardResponse = {
  boardId: number;
  name: string;
  projectName: string;
};

export type JiraMyWorkIssueResponse = {
  key: string;
  summary: string;
  statusName: string;
  statusCategory: JiraStatusCategory;
  priority: string | null;
  assigneeDisplayName: string | null;
  dueDate: string | null;
  availability: JiraAvailability;
};

export type JiraMyWorkResponse = {
  sprint: {
    name: string;
    endDate: string | null;
    remainingDays: number;
    totalIssueCount: number;
    doneIssueCount: number;
  } | null;
  issues: JiraMyWorkIssueResponse[];
};

export type JiraDependencyResponse = {
  linkId: string;
  issueKey: string;
  summary: string;
  statusName: string;
  statusCategory: JiraStatusCategory;
  priority: string | null;
  relationType: JiraDependencyRelation;
};

export type JiraIssueDetailResponse = {
  issue: Omit<JiraMyWorkIssueResponse, "availability">;
  availability: JiraAvailability;
  dependencies: JiraDependencyResponse[];
};

export type JiraDueItemResponse = {
  key: string;
  summary: string;
  statusName: string;
  statusCategory: JiraStatusCategory;
  dueDate: string;
  dDay: number;
};

export interface JiraDashboardRepository {
  getConnection(signal?: AbortSignal): Promise<JiraConnectionResponse>;
  getBoards(signal?: AbortSignal): Promise<JiraBoardResponse[]>;
  getAuthorizeUrl(signal?: AbortSignal): Promise<string>;
  getMyWork(
    boardId: number,
    signal?: AbortSignal,
  ): Promise<JiraMyWorkResponse>;
  getIssueDetail(
    issueKey: string,
    signal?: AbortSignal,
  ): Promise<JiraIssueDetailResponse>;
  transitionIssue(
    boardId: number,
    issueKey: string,
    targetStatusCategory: JiraStatusCategory,
    signal?: AbortSignal,
  ): Promise<JiraMyWorkIssueResponse>;
  getDueIssues(
    boardId: number,
    signal?: AbortSignal,
  ): Promise<JiraDueItemResponse[]>;
  disconnect(signal?: AbortSignal): Promise<void>;
}

function asRecord(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new TypeError("Expected object");
  }
  return value as Record<string, unknown>;
}

function asString(value: unknown) {
  if (typeof value !== "string") throw new TypeError("Expected string");
  return value;
}

function asNumber(value: unknown) {
  if (typeof value !== "number") throw new TypeError("Expected number");
  return value;
}

function asNullableString(value: unknown) {
  return value === null ? null : asString(value);
}

function parseStatusCategory(value: unknown): JiraStatusCategory {
  if (value === "new" || value === "indeterminate" || value === "done") {
    return value;
  }
  throw new TypeError("Invalid status category");
}

function parseAvailability(value: unknown): JiraAvailability {
  if (value === "blocked" || value === "waiting" || value === "ready") {
    return value;
  }
  throw new TypeError("Invalid availability");
}

function parseRelationType(value: unknown): JiraDependencyRelation {
  if (value === "blocking" || value === "reference" || value === "required") {
    return value;
  }
  throw new TypeError("Invalid relation type");
}

function parseConnection(value: unknown): JiraConnectionResponse {
  const connection = asRecord(value);
  if (typeof connection.connected !== "boolean") {
    throw new TypeError("Invalid connection");
  }
  return {
    connected: connection.connected,
    connectedAt: asNullableString(connection.connectedAt),
    siteUrl: asNullableString(connection.siteUrl),
  };
}

function parseBoards(value: unknown): JiraBoardResponse[] {
  if (!Array.isArray(value)) throw new TypeError("Expected board list");
  return value.map((item) => {
    const board = asRecord(item);
    return {
      boardId: asNumber(board.boardId),
      name: asString(board.name),
      projectName: asString(board.projectName),
    };
  });
}

function parseAuthorizeUrl(value: unknown) {
  return asString(asRecord(value).authorizeUrl);
}

function parseMyWorkIssue(value: unknown): JiraMyWorkIssueResponse {
  const issue = asRecord(value);
  return {
    key: asString(issue.key),
    summary: asString(issue.summary),
    statusName: asString(issue.statusName),
    statusCategory: parseStatusCategory(issue.statusCategory),
    priority: asNullableString(issue.priority),
    assigneeDisplayName: asNullableString(issue.assigneeDisplayName),
    dueDate: asNullableString(issue.dueDate),
    availability: parseAvailability(issue.availability),
  };
}

function parseMyWork(value: unknown): JiraMyWorkResponse {
  const work = asRecord(value);
  const sprint = work.sprint === null ? null : asRecord(work.sprint);
  if (!Array.isArray(work.issues)) throw new TypeError("Expected issue list");
  return {
    sprint: sprint
      ? {
          name: asString(sprint.name),
          endDate: asNullableString(sprint.endDate),
          remainingDays: asNumber(sprint.remainingDays),
          totalIssueCount: asNumber(sprint.totalIssueCount),
          doneIssueCount: asNumber(sprint.doneIssueCount),
        }
      : null,
    issues: work.issues.map(parseMyWorkIssue),
  };
}

function parseIssueDetail(value: unknown): JiraIssueDetailResponse {
  const detail = asRecord(value);
  const issue = asRecord(detail.issue);
  if (!Array.isArray(detail.dependencies)) {
    throw new TypeError("Expected dependency list");
  }
  return {
    issue: {
      key: asString(issue.key),
      summary: asString(issue.summary),
      statusName: asString(issue.statusName),
      statusCategory: parseStatusCategory(issue.statusCategory),
      priority: asNullableString(issue.priority),
      assigneeDisplayName: asNullableString(issue.assigneeDisplayName),
      dueDate: asNullableString(issue.dueDate),
    },
    availability: parseAvailability(detail.availability),
    dependencies: detail.dependencies.map((value) => {
      const dependency = asRecord(value);
      return {
        linkId: asString(dependency.linkId),
        issueKey: asString(dependency.issueKey),
        summary: asString(dependency.summary),
        statusName: asString(dependency.statusName),
        statusCategory: parseStatusCategory(dependency.statusCategory),
        priority: asNullableString(dependency.priority),
        relationType: parseRelationType(dependency.relationType),
      };
    }),
  };
}

function parseDueIssues(value: unknown): JiraDueItemResponse[] {
  if (!Array.isArray(value)) throw new TypeError("Expected due issue list");
  return value.map((item) => {
    const issue = asRecord(item);
    return {
      key: asString(issue.key),
      summary: asString(issue.summary),
      statusName: asString(issue.statusName),
      statusCategory: parseStatusCategory(issue.statusCategory),
      dueDate: asString(issue.dueDate),
      dDay: asNumber(issue.dDay),
    };
  });
}

class HttpJiraDashboardRepository implements JiraDashboardRepository {
  async getConnection(signal?: AbortSignal) {
    const response = await getJson("/api/jira/connection", parseConnection, {
      signal,
    });
    return response.data;
  }

  async getBoards(signal?: AbortSignal) {
    const response = await getJson("/api/jira/boards", parseBoards, { signal });
    return response.data;
  }

  async getAuthorizeUrl(signal?: AbortSignal) {
    const response = await getJson(
      "/api/jira/oauth/authorize",
      parseAuthorizeUrl,
      { signal },
    );
    return response.data;
  }

  async getMyWork(boardId: number, signal?: AbortSignal) {
    const response = await getJson(
      `/api/jira/boards/${boardId}/my-work`,
      parseMyWork,
      { signal },
    );
    return response.data;
  }

  async getIssueDetail(issueKey: string, signal?: AbortSignal) {
    const response = await getJson(
      `/api/jira/issues/${encodeURIComponent(issueKey)}/detail`,
      parseIssueDetail,
      { signal },
    );
    return response.data;
  }

  async transitionIssue(
    boardId: number,
    issueKey: string,
    targetStatusCategory: JiraStatusCategory,
    signal?: AbortSignal,
  ) {
    const response = await postJson<
      { targetStatusCategory: JiraStatusCategory },
      JiraMyWorkIssueResponse
    >(
      `/api/jira/boards/${boardId}/issues/${encodeURIComponent(issueKey)}/transition`,
      { targetStatusCategory },
      parseMyWorkIssue,
      { signal },
    );
    return response.data;
  }

  async getDueIssues(boardId: number, signal?: AbortSignal) {
    const response = await getJson(
      `/api/jira/boards/${boardId}/due-issues`,
      parseDueIssues,
      { signal },
    );
    return response.data;
  }

  async disconnect(signal?: AbortSignal) {
    await deleteWithoutBody("/api/jira/connection", { signal });
  }
}

export const jiraDashboardRepository: JiraDashboardRepository =
  new HttpJiraDashboardRepository();
