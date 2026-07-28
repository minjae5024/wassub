import type {
  JiraDueItemResponse,
  JiraIssueCardResponse,
  JiraSprintDashboardResponse,
} from "@/features/jira/api/jira-api";
import type { JiraKanbanIssue } from "@/features/jira/components/JiraKanbanBoard";
import type { JiraUpcomingDueIssue } from "@/features/jira/components/JiraUpcomingDueIssues";

export type JiraDashboardViewModel = {
  sprint: {
    name: string;
    periodLabel: string;
    remainingDays: number | null;
    totalIssues: number;
    completedIssues: number;
    progressPct: number;
  };
  issues: JiraKanbanIssue[];
  dueIssues: JiraUpcomingDueIssue[];
};

function normalizePriority(
  priority: string | null,
): JiraKanbanIssue["priority"] {
  return priority === "High" ||
    priority === "Medium" ||
    priority === "Low"
    ? priority
    : null;
}

function mapIssue(
  issue: JiraIssueCardResponse,
  status: JiraKanbanIssue["status"],
): JiraKanbanIssue {
  return {
    id: issue.key,
    title: issue.summary,
    priority: normalizePriority(issue.priority),
    status,
  };
}

function formatDate(value: string | null) {
  if (!value) return "날짜 없음";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "날짜 없음";
  return new Intl.DateTimeFormat("ko-KR", {
    month: "2-digit",
    day: "2-digit",
  }).format(date);
}

export function mapJiraDashboard(
  dashboard: JiraSprintDashboardResponse,
  dueIssues: JiraDueItemResponse[],
): JiraDashboardViewModel | null {
  if (!dashboard.hasActiveSprint || !dashboard.summary) {
    return null;
  }

  const { summary, kanban } = dashboard;
  return {
    sprint: {
      name: summary.name,
      periodLabel: `${formatDate(summary.startDate)} – ${formatDate(summary.endDate)}`,
      remainingDays: summary.dDay,
      totalIssues: summary.totalIssues,
      completedIssues: summary.doneIssues,
      progressPct: summary.progressPct,
    },
    issues: [
      ...kanban.todo.map((issue) => mapIssue(issue, "todo")),
      ...kanban.inProgress.map((issue) => mapIssue(issue, "inProgress")),
      ...kanban.done.map((issue) => mapIssue(issue, "done")),
    ],
    dueIssues: dueIssues.map((issue) => ({
      id: issue.key,
      title: issue.summary,
      status: issue.statusName || null,
      daysLeft: issue.dDay,
      dueDateLabel: issue.dueDate || null,
    })),
  };
}
