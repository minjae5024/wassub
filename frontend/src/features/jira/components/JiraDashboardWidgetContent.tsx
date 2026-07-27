import {
  JiraKanbanBoard,
  type JiraKanbanIssue,
} from "@/features/jira/components/JiraKanbanBoard";
import { JiraSprintSummary } from "@/features/jira/components/JiraSprintSummary";
import {
  JiraUpcomingDueIssues,
  type JiraUpcomingDueIssue,
} from "@/features/jira/components/JiraUpcomingDueIssues";

const jiraIssues: JiraKanbanIssue[] = [
  {
    id: "SCRUM-15",
    title: "SSE 구독 예외 처리 및 백오프 로직",
    priority: "Medium",
    status: "todo",
  },
  {
    id: "SCRUM-12",
    title: "대시보드 칸반보드 및 모달 연동",
    priority: "High",
    status: "inProgress",
  },
  {
    id: "SCRUM-07",
    title: "OAuth 2.0 토큰 암호화 저장소",
    priority: "High",
    status: "done",
  },
];

const jiraUpcomingDueIssues: JiraUpcomingDueIssue[] = [
  {
    id: "SCRUM-12",
    title: "대시보드 칸반보드 및 세부 모달 연동",
    status: "In Progress",
    daysLeft: 1,
    dueDateLabel: "내일",
  },
  {
    id: "SCRUM-15",
    title: "SSE 구독 예외 처리 및 지수 백오프 로직",
    status: "To Do",
    daysLeft: 3,
    dueDateLabel: "7/26",
  },
];

export function JiraDashboardWidgetContent() {
  return (
    <div className="relative z-[1] mt-5 space-y-4">
      <JiraSprintSummary totalStoryPoints={25} completedStoryPoints={17} />
      <JiraKanbanBoard ownerName="" issues={jiraIssues} />
      <JiraUpcomingDueIssues issues={jiraUpcomingDueIssues} />
    </div>
  );
}
