"use client";

import { useState } from "react";
import { JiraKanbanBoard } from "@/features/jira/components/JiraKanbanBoard";
import { JiraConnectButton } from "@/features/jira/components/JiraConnectButton";
import { JiraSprintSummary } from "@/features/jira/components/JiraSprintSummary";
import { JiraUpcomingDueIssues } from "@/features/jira/components/JiraUpcomingDueIssues";
import { useJiraDashboard } from "@/features/jira/hooks/use-jira-dashboard";
import { CATEGORY_BY_STATUS } from "@/features/jira/model/jira-dashboard-mapper";

export function JiraDashboardWidgetContent() {
  const { state, transitioningIssueKey, transitionIssue } = useJiraDashboard();
  const [transitionMessage, setTransitionMessage] = useState<string | null>(
    null,
  );

  if (state.status === "loading") {
    return <JiraWidgetMessage title="Jira 정보를 불러오는 중입니다." />;
  }

  if (state.status === "disconnected") {
    return (
      <JiraWidgetMessage
        title="Jira를 연동해주세요."
        description="연동하면 현재 스프린트와 이슈 진행 상태를 확인할 수 있습니다."
      >
        <JiraConnectButton />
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
    <div className="relative z-[1] flex h-full min-h-0 flex-col gap-2.5">
      {sprint ? (
        <JiraSprintSummary
          sprintName={sprint.name}
          periodLabel={sprint.periodLabel}
          remainingDays={sprint.remainingDays}
          totalIssues={sprint.totalIssues}
          completedIssues={sprint.completedIssues}
          progressPct={sprint.progressPct}
        />
      ) : (
        <p className="border-2 border-dashed border-line-subtle bg-surface-subtle p-2 text-center text-xs font-bold text-content-muted">
          진행 중인 스프린트가 없습니다.
        </p>
      )}
      {transitionMessage ? (
        <p
          role="alert"
          className="border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
        >
          {transitionMessage}
        </p>
      ) : null}
      <JiraKanbanBoard
        issues={issues}
        disabled={transitioningIssueKey !== null}
        className="flex-1"
        onIssueMove={(issueKey, _from, to) => {
          setTransitionMessage(null);
          void transitionIssue(issueKey, CATEGORY_BY_STATUS[to]).then(
            (result) => {
              if (!result.ok) setTransitionMessage(result.message);
            },
          );
        }}
      />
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
