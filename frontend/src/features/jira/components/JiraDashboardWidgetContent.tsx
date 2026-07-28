"use client";

import { JiraKanbanBoard } from "@/features/jira/components/JiraKanbanBoard";
import { JiraSprintSummary } from "@/features/jira/components/JiraSprintSummary";
import { JiraUpcomingDueIssues } from "@/features/jira/components/JiraUpcomingDueIssues";
import { useJiraDashboard } from "@/features/jira/hooks/use-jira-dashboard";

export function JiraDashboardWidgetContent() {
  const state = useJiraDashboard();

  if (state.status === "loading") {
    return <JiraWidgetMessage title="Jira 정보를 불러오는 중입니다." />;
  }

  if (state.status === "disconnected") {
    return (
      <JiraWidgetMessage
        title="Jira를 연동해주세요."
        description="연동하면 현재 스프린트와 이슈 진행 상태를 확인할 수 있습니다."
      >
        <button
          type="button"
          disabled
          className="mt-3 border-2 border-line bg-surface-subtle px-3 py-2 font-mono text-xs font-black text-content-muted disabled:cursor-not-allowed disabled:opacity-60"
        >
          Jira 연동하기 · 준비 중
        </button>
      </JiraWidgetMessage>
    );
  }

  if (state.status === "empty") {
    return (
      <JiraWidgetMessage
        title="진행 중인 스프린트가 없습니다."
        description="활성 스프린트가 시작되면 이슈 현황이 여기에 표시됩니다."
      />
    );
  }

  if (state.status === "error") {
    return (
      <JiraWidgetMessage
        title="Jira 정보를 표시할 수 없습니다."
        description={state.message}
      />
    );
  }

  const { sprint, issues, dueIssues } = state.data;
  return (
    <div className="relative z-[1] flex min-h-full flex-col gap-2.5">
      <JiraSprintSummary
        sprintName={sprint.name}
        periodLabel={sprint.periodLabel}
        remainingDays={sprint.remainingDays}
        totalIssues={sprint.totalIssues}
        completedIssues={sprint.completedIssues}
        progressPct={sprint.progressPct}
      />
      <JiraKanbanBoard ownerName="" issues={issues} className="flex-1" />
      <JiraUpcomingDueIssues issues={dueIssues} />
    </div>
  );
}

function JiraWidgetMessage({
  title,
  description,
  children,
}: {
  title: string;
  description?: string;
  children?: React.ReactNode;
}) {
  return (
    <div className="grid min-h-full place-items-center border-2 border-dashed border-line-subtle bg-surface-subtle p-5 text-center">
      <div>
        <p className="text-sm font-black text-content">{title}</p>
        {description ? (
          <p className="mt-1 text-xs leading-5 text-content-muted">
            {description}
          </p>
        ) : null}
        {children}
      </div>
    </div>
  );
}
