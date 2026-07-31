import type {
  JiraDueItemResponse,
  JiraMyWorkIssueResponse,
  JiraMyWorkResponse,
  JiraStatusCategory,
} from "@/features/jira/api/jira-api";
import type {
  JiraKanbanIssue,
  JiraKanbanStatus,
} from "@/features/jira/components/JiraKanbanBoard";
import type { JiraUpcomingDueIssue } from "@/features/jira/components/JiraUpcomingDueIssues";

export type JiraDashboardViewModel = {
  boardId: number;
  sprint: {
    name: string;
    periodLabel: string;
    remainingDays: number;
    totalIssues: number;
    completedIssues: number;
    progressPct: number;
  } | null;
  issues: JiraKanbanIssue[];
  dueIssues: JiraUpcomingDueIssue[];
  dueIssuesError: string | null;
};

export const STATUS_BY_CATEGORY: Record<
  JiraStatusCategory,
  JiraKanbanStatus
> = {
  new: "todo",
  indeterminate: "inProgress",
  done: "done",
};

export const CATEGORY_BY_STATUS: Record<
  JiraKanbanStatus,
  JiraStatusCategory
> = {
  todo: "new",
  inProgress: "indeterminate",
  done: "done",
};

function formatDate(value: string | null) {
  if (!value) return "날짜 없음";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "날짜 없음";
  return new Intl.DateTimeFormat("ko-KR", {
    month: "2-digit",
    day: "2-digit",
  }).format(date);
}

export function mapMyWorkIssue(
  issue: JiraMyWorkIssueResponse,
): JiraKanbanIssue {
  return {
    id: issue.key,
    title: issue.summary,
    priority: issue.priority,
    status: STATUS_BY_CATEGORY[issue.statusCategory],
    statusName: issue.statusName,
    assigneeName: issue.assigneeDisplayName,
    dueDate: issue.dueDate,
    availability: issue.availability,
  };
}

export function mapJiraDashboard(
  boardId: number,
  myWork: JiraMyWorkResponse,
  dueIssues: JiraDueItemResponse[],
  dueIssuesError: string | null = null,
): JiraDashboardViewModel {
  const sprint = myWork.sprint;
  return {
    boardId,
    sprint: sprint
      ? {
          name: sprint.name,
          periodLabel: `종료 ${formatDate(sprint.endDate)}`,
          remainingDays: sprint.remainingDays,
          totalIssues: sprint.totalIssueCount,
          completedIssues: sprint.doneIssueCount,
          progressPct:
            sprint.totalIssueCount === 0
              ? 0
              : Math.round(
                  (sprint.doneIssueCount / sprint.totalIssueCount) * 100,
                ),
        }
      : null,
    issues: myWork.issues.map(mapMyWorkIssue),
    dueIssues: dueIssues.map((issue) => ({
      id: issue.key,
      title: issue.summary,
      status: issue.statusName || null,
      daysLeft: issue.dDay,
      dueDateLabel: issue.dueDate || null,
    })),
    dueIssuesError,
  };
}
