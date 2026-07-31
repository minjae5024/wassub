"use client";

import { useState } from "react";
import { createPortal } from "react-dom";
import {
  DndContext,
  DragOverlay,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragStartEvent,
} from "@dnd-kit/core";
import type { JiraAvailability } from "@/features/jira/api/jira-api";

export type JiraKanbanStatus = "todo" | "inProgress" | "done";

export type JiraKanbanIssue = {
  id: string;
  title: string;
  priority: string | null;
  status: JiraKanbanStatus;
  statusName: string;
  assigneeName: string | null;
  dueDate: string | null;
  availability: JiraAvailability;
};

type JiraKanbanBoardProps = {
  issues: JiraKanbanIssue[];
  className?: string;
  disabled?: boolean;
  selectedIssueId?: string | null;
  onIssueSelect?: (issueId: string) => void;
  onIssueMove?: (
    issueId: string,
    from: JiraKanbanStatus,
    to: JiraKanbanStatus,
  ) => void;
};

const columns: {
  status: JiraKanbanStatus;
  label: string;
  dotClassName: string;
  badgeClassName: string;
}[] = [
  {
    status: "todo",
    label: "To Do",
    dotClassName: "border border-line bg-surface",
    badgeClassName: "bg-surface text-content",
  },
  {
    status: "inProgress",
    label: "In Progress",
    dotClassName: "bg-accent",
    badgeClassName: "bg-accent text-on-strong",
  },
  {
    status: "done",
    label: "Done",
    dotClassName: "bg-success",
    badgeClassName: "bg-success text-on-strong",
  },
];

const PRIORITY_ORDER = new Map<string, number>([
  ["Highest", 0],
  ["High", 1],
  ["Medium", 2],
  ["Low", 3],
  ["Lowest", 4],
]);

function compareIssues(left: JiraKanbanIssue, right: JiraKanbanIssue) {
  const priority =
    (PRIORITY_ORDER.get(left.priority ?? "") ?? 5) -
    (PRIORITY_ORDER.get(right.priority ?? "") ?? 5);
  return priority || left.id.localeCompare(right.id);
}

export function JiraKanbanBoard({
  issues,
  className = "",
  disabled = false,
  selectedIssueId,
  onIssueSelect,
  onIssueMove,
}: JiraKanbanBoardProps) {
  const [activeIssue, setActiveIssue] = useState<JiraKanbanIssue | null>(null);
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
  );

  function handleDragStart(event: DragStartEvent) {
    setActiveIssue(
      (event.active.data.current?.issue as JiraKanbanIssue | undefined) ?? null,
    );
  }

  function handleDragEnd(event: DragEndEvent) {
    setActiveIssue(null);
    const issue = event.active.data.current?.issue as
      | JiraKanbanIssue
      | undefined;
    const target = event.over?.data.current?.status as
      | JiraKanbanStatus
      | undefined;
    if (!issue || !target || issue.status === target) return;
    onIssueMove?.(issue.id, issue.status, target);
  }

  return (
    <DndContext
      sensors={sensors}
      onDragStart={handleDragStart}
      onDragCancel={() => setActiveIssue(null)}
      onDragEnd={handleDragEnd}
    >
      <section
        aria-labelledby="jira-kanban-title"
        className={`flex min-h-0 flex-col overflow-hidden ${className}`}
      >
        <div className="flex flex-wrap items-center justify-between gap-1">
          <h3 id="jira-kanban-title" className="text-xs font-black text-content">
            내 담당 이슈 칸반보드
          </h3>
          <span className="text-[10px] font-medium text-content-subtle">
            우선순위순 · 열 사이로 드래그해 상태 변경
          </span>
        </div>

        <div className="mt-1.5 grid min-h-0 flex-1 gap-2 sm:grid-cols-3">
          {columns.map((column) => (
            <JiraKanbanColumn
              key={column.status}
              column={column}
              issues={issues
                .filter((issue) => issue.status === column.status)
                .sort(compareIssues)}
              disabled={disabled}
              selectedIssueId={selectedIssueId}
              onIssueSelect={onIssueSelect}
            />
          ))}
        </div>
      </section>
      {activeIssue && typeof document !== "undefined"
        ? createPortal(
            <DragOverlay className="pointer-events-none z-[100]">
              <div className="w-full border-2 border-line bg-surface p-1.5 shadow-[4px_4px_0_var(--theme-line)]">
                <IssueCardContent issue={activeIssue} />
              </div>
            </DragOverlay>,
            document.body,
          )
        : null}
    </DndContext>
  );
}

function JiraKanbanColumn({
  column,
  issues,
  disabled,
  selectedIssueId,
  onIssueSelect,
}: {
  column: (typeof columns)[number];
  issues: JiraKanbanIssue[];
  disabled: boolean;
  selectedIssueId?: string | null;
  onIssueSelect?: (issueId: string) => void;
}) {
  const { isOver, setNodeRef } = useDroppable({
    id: `jira-column-${column.status}`,
    data: { status: column.status },
    disabled,
  });

  return (
    <div
      ref={setNodeRef}
      className={`flex min-h-0 min-w-0 flex-col border-2 border-line p-1.5 ${
        isOver ? "bg-highlight" : "bg-surface-subtle"
      }`}
    >
      <div className="flex items-center justify-between border-b-2 border-line pb-1 font-mono text-[10px] font-black uppercase tracking-wider">
        <span className="flex items-center gap-1.5">
          <span
            aria-hidden="true"
            className={`size-2 rounded-full ${column.dotClassName}`}
          />
          {column.label}
        </span>
        <span
          className={`border border-line px-1.5 py-0.5 text-[9px] ${column.badgeClassName}`}
        >
          {issues.length}
        </span>
      </div>

      <ul className="mt-1.5 flex min-h-0 flex-1 flex-col gap-1.5 overflow-y-auto overscroll-contain pr-1">
        {issues.map((issue) => (
          <DraggableIssueCard
            key={issue.id}
            issue={issue}
            disabled={disabled}
            selected={selectedIssueId === issue.id}
            onSelect={onIssueSelect}
          />
        ))}
        {issues.length === 0 ? (
          <li className="border border-dashed border-line-subtle p-2 text-center text-[10px] text-content-subtle">
            이슈 없음
          </li>
        ) : null}
      </ul>
    </div>
  );
}

function DraggableIssueCard({
  issue,
  disabled,
  selected,
  onSelect,
}: {
  issue: JiraKanbanIssue;
  disabled: boolean;
  selected: boolean;
  onSelect?: (issueId: string) => void;
}) {
  const { attributes, listeners, setNodeRef, isDragging } = useDraggable({
    id: issue.id,
    data: { issue },
    disabled,
  });

  return (
    <li
      ref={setNodeRef}
      className={`relative border-2 border-line p-1.5 shadow-[2px_2px_0_var(--theme-line)] ${
        selected ? "bg-highlight" : "bg-surface"
      } ${isDragging ? "opacity-30" : ""}`}
    >
      <button
        type="button"
        {...listeners}
        {...attributes}
        aria-label={`${issue.id} ${issue.title} 선택 및 드래그`}
        onClick={(event) => {
          if (!onSelect) return;
          event.stopPropagation();
          onSelect(issue.id);
        }}
        onKeyDown={(event) => {
          if (onSelect) event.stopPropagation();
        }}
        disabled={disabled}
        className="absolute inset-0 z-0 cursor-grab disabled:cursor-wait"
      />
      <div className="pointer-events-none relative z-[1]">
        <IssueCardContent
          issue={issue}
          onCopyIssueKey={() => {
            void navigator.clipboard.writeText(issue.id).catch(() => undefined);
          }}
        />
      </div>
    </li>
  );
}

function IssueCardContent({
  issue,
  onCopyIssueKey,
}: {
  issue: JiraKanbanIssue;
  onCopyIssueKey?: () => void;
}) {
  return (
    <>
      <span className="flex items-center justify-between gap-2">
        {onCopyIssueKey ? (
          <button
            type="button"
            aria-label={`${issue.id} 이슈 키 복사`}
            title="이슈 키 복사"
            onClick={(event) => {
              event.stopPropagation();
              onCopyIssueKey();
            }}
            className="pointer-events-auto bg-[#0052cc] px-1 py-0.5 font-mono text-[9px] font-black text-white hover:bg-[#0747a6] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
          >
            {issue.id}
          </button>
        ) : (
          <span className="bg-[#0052cc] px-1 py-0.5 font-mono text-[9px] font-black text-white">
            {issue.id}
          </span>
        )}
        <PriorityBadge priority={issue.priority} />
      </span>
      <span className="mt-1 line-clamp-1 block text-[11px] font-black leading-snug">
        {issue.title}
      </span>
      <span className="mt-1 flex items-center justify-between gap-2 text-[9px] text-content-muted">
        <span>{issue.statusName}</span>
        <span className="font-black">{issue.availability}</span>
      </span>
    </>
  );
}

function PriorityBadge({ priority }: { priority: string | null }) {
  const className =
    priority === "Highest" || priority === "High"
      ? "bg-danger text-white"
      : priority === "Medium"
        ? "bg-highlight text-content"
        : "bg-surface text-content-muted";
  return (
    <span
      className={`border border-line px-1 text-[9px] font-black ${className}`}
    >
      {priority ?? "미설정"}
    </span>
  );
}
