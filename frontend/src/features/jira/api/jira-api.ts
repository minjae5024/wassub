import { authTokenStore } from "@/features/auth/storage/auth-token-store";
import { getJson } from "@/lib/api/http-client";

export type JiraStatusCategory = "new" | "indeterminate" | "done";

export type JiraConnectionResponse = {
  connected: boolean;
  connectedAt: string | null;
  siteUrl: string | null;
};

export type JiraIssueCardResponse = {
  key: string;
  summary: string;
  statusCategory: JiraStatusCategory;
  assigneeName: string | null;
  assigneeAvatar: string | null;
  issueType: string;
  priority: string | null;
};

export type JiraSprintDashboardResponse = {
  hasActiveSprint: boolean;
  summary: {
    name: string;
    goal: string;
    startDate: string | null;
    endDate: string | null;
    dDay: number | null;
    totalIssues: number;
    doneIssues: number;
    progressPct: number;
  } | null;
  kanban: {
    todo: JiraIssueCardResponse[];
    inProgress: JiraIssueCardResponse[];
    done: JiraIssueCardResponse[];
  };
  workload: {
    name: string;
    avatar: string | null;
    done: number;
    doing: number;
    todo: number;
  }[];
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
  getSprintDashboard(
    boardId: number,
    signal?: AbortSignal,
  ): Promise<JiraSprintDashboardResponse>;
  getDueIssues(
    boardId: number,
    signal?: AbortSignal,
  ): Promise<JiraDueItemResponse[]>;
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
  if (value === null) return null;
  return asString(value);
}

function parseStatusCategory(value: unknown): JiraStatusCategory {
  if (value === "new" || value === "indeterminate" || value === "done") {
    return value;
  }
  throw new TypeError("Invalid status category");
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

function parseIssueCard(value: unknown): JiraIssueCardResponse {
  const issue = asRecord(value);
  return {
    key: asString(issue.key),
    summary: asString(issue.summary),
    statusCategory: parseStatusCategory(issue.statusCategory),
    assigneeName: asNullableString(issue.assigneeName),
    assigneeAvatar: asNullableString(issue.assigneeAvatar),
    issueType: asString(issue.issueType),
    priority: asNullableString(issue.priority),
  };
}

function parseSprintDashboard(value: unknown): JiraSprintDashboardResponse {
  const dashboard = asRecord(value);
  const kanban = asRecord(dashboard.kanban);
  const summary =
    dashboard.summary === null ? null : asRecord(dashboard.summary);

  if (typeof dashboard.hasActiveSprint !== "boolean") {
    throw new TypeError("Invalid sprint state");
  }

  return {
    hasActiveSprint: dashboard.hasActiveSprint,
    summary: summary
      ? {
          name: asString(summary.name),
          goal: asString(summary.goal),
          startDate: asNullableString(summary.startDate),
          endDate: asNullableString(summary.endDate),
          dDay: summary.dDay === null ? null : asNumber(summary.dDay),
          totalIssues: asNumber(summary.totalIssues),
          doneIssues: asNumber(summary.doneIssues),
          progressPct: asNumber(summary.progressPct),
        }
      : null,
    kanban: {
      todo: (kanban.todo as unknown[]).map(parseIssueCard),
      inProgress: (kanban.inProgress as unknown[]).map(parseIssueCard),
      done: (kanban.done as unknown[]).map(parseIssueCard),
    },
    workload: (dashboard.workload as unknown[]).map((value) => {
      const member = asRecord(value);
      return {
        name: asString(member.name),
        avatar: asNullableString(member.avatar),
        done: asNumber(member.done),
        doing: asNumber(member.doing),
        todo: asNumber(member.todo),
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
  private getAccessToken() {
    return authTokenStore.load()?.accessToken;
  }

  async getConnection(signal?: AbortSignal) {
    const response = await getJson("/api/jira/connection", parseConnection, {
      accessToken: this.getAccessToken(),
      signal,
    });
    return response.data;
  }

  async getSprintDashboard(boardId: number, signal?: AbortSignal) {
    const response = await getJson(
      `/api/jira/boards/${boardId}/sprint-dashboard`,
      parseSprintDashboard,
      { accessToken: this.getAccessToken(), signal },
    );
    return response.data;
  }

  async getDueIssues(boardId: number, signal?: AbortSignal) {
    const response = await getJson(
      `/api/jira/boards/${boardId}/due-issues`,
      parseDueIssues,
      { accessToken: this.getAccessToken(), signal },
    );
    return response.data;
  }
}

export const jiraDashboardRepository: JiraDashboardRepository =
  new HttpJiraDashboardRepository();
