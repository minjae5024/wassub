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
    title: "대시보드 칸반 보드 및 모달 연동",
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
    title: "대시보드 칸반 보드 및 상세 모달 연동",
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
  {
    id: "SCRUM-18",
    title: "대시보드 위젯 반응형 레이아웃 정리",
    status: "To Do",
    daysLeft: 5,
    dueDateLabel: "7/28",
  },
];

export function JiraDashboardWidgetContent() {
  return (
    <div className="relative z-[1] flex min-h-full flex-col gap-2.5">
      <JiraSprintSummary
        sprintName="Sprint 3"
        periodLabel="07.22 – 08.02"
        remainingDays={4}
        totalStoryPoints={25}
        completedStoryPoints={17}
      />
      <JiraKanbanBoard ownerName="" issues={jiraIssues} className="flex-1" />
      <JiraUpcomingDueIssues issues={jiraUpcomingDueIssues} />
    </div>
  );
}
