import {
  JiraKanbanBoard,
  type JiraKanbanIssue,
} from "@/features/jira/components/JiraKanbanBoard";
import { JiraSprintSummary } from "@/features/jira/components/JiraSprintSummary";
import {
  JiraUpcomingDueIssues,
  type JiraUpcomingDueIssue,
} from "@/features/jira/components/JiraUpcomingDueIssues";

const previewIssues: JiraKanbanIssue[] = [
  {
    id: "SCRUM-15",
    title: "SSE 구독 예외 처리 및 백오프 로직",
    priority: "Medium",
    status: "todo",
    statusName: "To Do",
    assigneeName: "홍길동",
    dueDate: "2026-08-02",
    availability: "ready",
  },
  {
    id: "SCRUM-12",
    title: "대시보드 칸반보드 및 모달 연동",
    priority: "High",
    status: "inProgress",
    statusName: "In Progress",
    assigneeName: "홍길동",
    dueDate: "2026-08-01",
    availability: "waiting",
  },
  {
    id: "SCRUM-07",
    title: "OAuth 2.0 토큰 암호화 저장소",
    priority: "High",
    status: "done",
    statusName: "Done",
    assigneeName: "홍길동",
    dueDate: null,
    availability: "ready",
  },
];

const previewUpcomingDueIssues: JiraUpcomingDueIssue[] = [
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

export default function JiraComponentsPreviewPage() {
  return (
    <main className="mx-auto w-full max-w-5xl">
      <header className="mb-6">
        <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
          Component preview
        </p>
        <h1 className="mt-2 font-mono text-3xl font-black tracking-[-0.05em]">
          Jira 대시보드 컴포넌트
        </h1>
        <p className="mt-2 text-sm text-content-muted">
          스프린트 요약과 내 담당 이슈 칸반보드의 화면 구성을 확인합니다.
        </p>
      </header>

      <div className="space-y-5 border-2 border-line bg-surface p-4 shadow-[5px_5px_0_var(--theme-line)] sm:p-5">
        <JiraSprintSummary
          sprintName="Sprint 3"
          periodLabel="07.22 – 08.02"
          remainingDays={4}
          totalIssues={25}
          completedIssues={17}
          progressPct={68}
        />

        <JiraKanbanBoard issues={previewIssues} />

        <JiraUpcomingDueIssues issues={previewUpcomingDueIssues} />
      </div>
    </main>
  );
}
