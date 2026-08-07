"use client";

import { useEffect, useState } from "react";
import type { DashboardWidgetContentProps } from "@/features/dashboard/components/DashboardWidgetContent";
import {
  jiraDashboardRepository,
  type JiraAvailability,
  type JiraIssueDetailResponse,
  type JiraStatusCategory,
} from "@/features/jira/api/jira-api";
import { JiraBoardSelectionDialog } from "@/features/jira/components/JiraBoardSelectionDialog";
import { useJiraDashboardContext } from "@/features/jira/components/JiraDashboardProvider";
import { JiraKanbanBoard } from "@/features/jira/components/JiraKanbanBoard";
import { JiraSprintSummary } from "@/features/jira/components/JiraSprintSummary";
import { CATEGORY_BY_STATUS } from "@/features/jira/model/jira-dashboard-mapper";
import { ApiRequestError } from "@/lib/api/http-client";

type DetailState =
  | { status: "idle" }
  | { status: "ready"; data: JiraIssueDetailResponse }
  | { status: "error"; issueKey: string; message: string };

type DisplayDetailState =
  | DetailState
  | { status: "loading" };

const STATUS_LABEL: Record<JiraStatusCategory, string> = {
  new: "To Do",
  indeterminate: "In Progress",
  done: "Done",
};

const AVAILABILITY_LABEL: Record<JiraAvailability, string> = {
  blocked: "차단됨",
  waiting: "대기 중",
  ready: "시작 가능",
};

export function JiraDetailWidgetContent({
  initialIssueKey,
}: DashboardWidgetContentProps) {
  return initialIssueKey ? (
    <JiraDirectIssueDetail issueKey={initialIssueKey} />
  ) : (
    <JiraWorkDetailContent />
  );
}

export function JiraDirectIssueDetail({ issueKey }: { issueKey: string }) {
  const [detail, setDetail] = useState<DetailState>({ status: "idle" });

  useEffect(() => {
    const controller = new AbortController();
    void jiraDashboardRepository
      .getIssueDetail(issueKey, controller.signal)
      .then((data) => setDetail({ status: "ready", data }))
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setDetail({
          status: "error",
          issueKey,
          message: getDetailErrorMessage(error),
        });
      });
    return () => controller.abort();
  }, [issueKey]);

  const displayedDetail: DisplayDetailState =
    detail.status === "ready" && detail.data.issue.key === issueKey
      ? detail
      : detail.status === "error" && detail.issueKey === issueKey
        ? detail
        : { status: "loading" };

  return (
    <div className="mx-auto max-w-2xl py-6">
      <IssueDetailPanel state={displayedDetail} />
    </div>
  );
}

function JiraWorkDetailContent() {
  const {
    state,
    boardDialog,
    transitioningIssueKey,
    transitionIssue,
    openBoardSelection,
    closeBoardSelection,
    selectBoard,
  } = useJiraDashboardContext();
  const [selectedIssueId, setSelectedIssueId] = useState<string | null>(null);
  const [detail, setDetail] = useState<DetailState>({ status: "idle" });
  const [transitionMessage, setTransitionMessage] = useState<string | null>(
    null,
  );

  const issues = state.status === "ready" ? state.data.issues : [];
  const effectiveSelectedIssueId =
    selectedIssueId && issues.some((issue) => issue.id === selectedIssueId)
      ? selectedIssueId
      : (issues[0]?.id ?? null);

  useEffect(() => {
    if (!effectiveSelectedIssueId) return;
    const controller = new AbortController();
    void jiraDashboardRepository
      .getIssueDetail(effectiveSelectedIssueId, controller.signal)
      .then((data) => setDetail({ status: "ready", data }))
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setDetail({
          status: "error",
          issueKey: effectiveSelectedIssueId,
          message: getDetailErrorMessage(error),
        });
      });
    return () => controller.abort();
  }, [effectiveSelectedIssueId]);

  if (state.status === "loading") {
    return <DetailMessage message="Jira 내 작업을 불러오는 중입니다." />;
  }
  if (state.status === "disconnected") {
    return <DetailMessage message="Jira 연동이 필요합니다." />;
  }
  if (state.status === "boardRequired") {
    return (
      <div className="relative min-h-80 py-6">
        <DetailMessage message="표시할 Jira 보드를 선택해주세요." />
        <button
          type="button"
          onClick={openBoardSelection}
          className="mx-auto mt-3 block border-2 border-line bg-highlight px-3 py-2 font-mono text-xs font-black"
        >
          보드 선택
        </button>
        <JiraBoardSelectionDialog
          state={boardDialog}
          onClose={closeBoardSelection}
          onSelect={selectBoard}
        />
      </div>
    );
  }
  if (state.status === "empty") {
    return (
      <div className="relative min-h-80 py-6">
        <DetailMessage message="접근 가능한 Jira 보드가 없습니다." />
        <JiraBoardSelectionDialog
          state={boardDialog}
          onClose={closeBoardSelection}
          onSelect={selectBoard}
        />
      </div>
    );
  }
  if (state.status === "error") {
    return <DetailMessage message={state.message} error />;
  }

  const { sprint } = state.data;
  const displayedDetail: DisplayDetailState = !effectiveSelectedIssueId
    ? { status: "idle" }
    : detail.status === "ready" &&
        detail.data.issue.key === effectiveSelectedIssueId
      ? detail
      : detail.status === "error" &&
          detail.issueKey === effectiveSelectedIssueId
        ? detail
        : { status: "loading" };
  return (
    <div className="relative py-3 lg:flex lg:h-full lg:min-h-0 lg:flex-col">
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
        <DetailMessage message="진행 중인 스프린트가 없습니다." />
      )}

      {transitionMessage ? (
        <p
          role="alert"
          className="mt-3 shrink-0 border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
        >
          {transitionMessage}
        </p>
      ) : null}

      <div className="mt-3 grid gap-3 lg:min-h-0 lg:flex-1 lg:grid-cols-[minmax(0,1.5fr)_minmax(18rem,0.65fr)]">
        <JiraKanbanBoard
          issues={issues}
          disabled={transitioningIssueKey !== null}
          selectedIssueId={effectiveSelectedIssueId}
          onIssueSelect={setSelectedIssueId}
          onIssueMove={(issueKey, _from, to) => {
            setTransitionMessage(null);
            void transitionIssue(issueKey, CATEGORY_BY_STATUS[to]).then(
              (result) => {
                if (!result.ok) {
                  setTransitionMessage(result.message);
                  return;
                }
                if (issueKey === effectiveSelectedIssueId) {
                  void jiraDashboardRepository
                    .getIssueDetail(issueKey)
                    .then((data) => setDetail({ status: "ready", data }))
                    .catch(() => undefined);
                }
              },
            );
          }}
          className="h-[28rem] lg:h-auto lg:min-h-0"
        />

        <aside
          aria-label="선택 이슈 상세"
          className="min-h-0 lg:overflow-y-auto lg:overscroll-contain lg:pr-1"
        >
          <IssueDetailPanel state={displayedDetail} />
        </aside>
      </div>
      <JiraBoardSelectionDialog
        state={boardDialog}
        onClose={closeBoardSelection}
        onSelect={selectBoard}
      />
    </div>
  );
}

function IssueDetailPanel({ state }: { state: DisplayDetailState }) {
  if (state.status === "idle") {
    return <DetailMessage message="상세 정보를 볼 이슈를 선택해주세요." />;
  }
  if (state.status === "loading") {
    return <DetailMessage message="이슈 상세 정보를 불러오는 중입니다." />;
  }
  if (state.status === "error") {
    return <DetailMessage message={state.message} error />;
  }

  const { issue, availability, dependencies } = state.data;
  return (
    <div className="border-2 border-line bg-surface p-3 shadow-[3px_3px_0_var(--theme-line)]">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-mono text-xs font-black text-[#0052cc]">
            {issue.key}
          </p>
          <h3 className="mt-1 text-base font-black leading-snug text-content">
            {issue.summary}
          </h3>
        </div>
        <AvailabilityBadge value={availability} />
      </div>

      <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1.5 border-y-2 border-line py-2.5 text-xs">
        <dt className="font-black text-content-muted">상태</dt>
        <dd>{issue.statusName || STATUS_LABEL[issue.statusCategory]}</dd>
        <dt className="font-black text-content-muted">우선순위</dt>
        <dd>{issue.priority ?? "미설정"}</dd>
        <dt className="font-black text-content-muted">담당자</dt>
        <dd>{issue.assigneeDisplayName ?? "담당자 없음"}</dd>
        <dt className="font-black text-content-muted">마감일</dt>
        <dd>{issue.dueDate ?? "마감일 없음"}</dd>
      </dl>

      <section aria-labelledby="jira-dependencies-title" className="mt-3">
        <h4 id="jira-dependencies-title" className="text-sm font-black">
          Jira 선행 작업
        </h4>
        <p className="mt-1 text-[10px] text-content-muted">
          Jira에 등록된 이슈 링크를 읽기 전용으로 표시합니다.
        </p>
        <div className="mt-2 space-y-2">
          {dependencies.map((dependency) => (
            <article
              key={dependency.linkId}
              className="border-l-4 border-line bg-surface-subtle p-2.5"
            >
              <div className="flex items-start justify-between gap-2">
                <strong className="text-sm">
                  <span className="font-mono text-[#0052cc]">
                    {dependency.issueKey}
                  </span>{" "}
                  {dependency.summary}
                </strong>
                <span className="shrink-0 border border-line bg-surface px-2 py-0.5 text-[9px] font-black">
                  {relationLabel(dependency.relationType)}
                </span>
              </div>
              <p className="mt-1.5 text-[10px] text-content-muted">
                {dependency.statusName ||
                  STATUS_LABEL[dependency.statusCategory]}{" "}
                · {dependency.priority ?? "우선순위 미설정"}
              </p>
            </article>
          ))}
          {dependencies.length === 0 ? (
            <div className="border-2 border-dashed border-line-subtle p-3 text-center text-xs text-content-muted">
              Jira에 등록된 선행 작업이 없습니다.
            </div>
          ) : null}
        </div>
      </section>
    </div>
  );
}

function AvailabilityBadge({ value }: { value: JiraAvailability }) {
  const className =
    value === "blocked"
      ? "bg-danger text-white"
      : value === "waiting"
        ? "bg-highlight text-content"
        : "bg-success text-white";
  return (
    <span
      className={`shrink-0 border border-line px-2 py-1 font-mono text-[9px] font-black ${className}`}
    >
      {AVAILABILITY_LABEL[value]}
    </span>
  );
}

function DetailMessage({
  message,
  error = false,
}: {
  message: string;
  error?: boolean;
}) {
  return (
    <div
      role={error ? "alert" : undefined}
      className={`border-2 border-dashed p-6 text-center text-sm font-bold ${
        error
          ? "border-danger bg-danger/10 text-danger-content"
          : "border-line-subtle bg-surface-subtle text-content-muted"
      }`}
    >
      {message}
    </div>
  );
}

function getDetailErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "이슈 상세 정보를 불러오지 못했습니다.";
  }
  if (error.status === 403) return "Jira를 다시 연동하거나 권한을 확인해주세요.";
  if (error.status === 404) return "Jira 연결 또는 대상 이슈를 찾을 수 없습니다.";
  if (error.status === 429) return "Jira 요청이 많습니다. 잠시 후 다시 시도해주세요.";
  if (error.status === 503 || error.status === 0 || error.status >= 500) {
    return "Jira 연결에 실패했습니다.";
  }
  return error.message;
}

function relationLabel(relation: JiraIssueDetailResponse["dependencies"][number]["relationType"]) {
  if (relation === "blocking") return "현재 차단";
  if (relation === "required") return "필수 선행";
  return "참고";
}
