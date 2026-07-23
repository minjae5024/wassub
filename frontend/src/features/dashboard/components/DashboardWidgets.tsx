"use client";

import {
  DndContext,
  MouseSensor,
  TouchSensor,
  closestCenter,
  useSensor,
  useSensors,
  type DragEndEvent,
} from "@dnd-kit/core";
import {
  SortableContext,
  arrayMove,
  rectSortingStrategy,
  useSortable,
} from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import Link from "next/link";
import { useEffect, useState, type ReactNode } from "react";
import { readVisibleWidgetIds } from "@/features/dashboard/widget-preferences";
import {
  DASHBOARD_WIDGET_BY_ID,
  DEFAULT_WIDGET_ORDER,
  type DashboardWidget,
  type DashboardWidgetId,
} from "@/features/dashboard/widgets";
import { MeetingTemplateMenu } from "@/features/notion/components/MeetingTemplateMenu";

const STORAGE_KEY = "wassub.dashboard.widget-order";
const LEGACY_STORAGE_KEY = "syncly.dashboard.widget-order";

const notionMeetingTemplates = [
  { id: "daily-scrum", name: "데일리 스크럼" },
  { id: "sprint-planning", name: "스프린트 계획 회의" },
  { id: "retrospective", name: "스프린트 회고" },
] as const;

export function DashboardWidgets() {
  const [order, setOrder] =
    useState<DashboardWidgetId[]>(DEFAULT_WIDGET_ORDER);
  const [visibleWidgetIds, setVisibleWidgetIds] =
    useState<DashboardWidgetId[]>(DEFAULT_WIDGET_ORDER);
  const [expandedWidgetId, setExpandedWidgetId] =
    useState<DashboardWidgetId | null>(null);
  const sensors = useSensors(
    useSensor(MouseSensor, {
      activationConstraint: { distance: 6 },
    }),
    useSensor(TouchSensor, {
      activationConstraint: { delay: 180, tolerance: 6 },
    }),
  );

  useEffect(() => {
    const frameId = window.requestAnimationFrame(() => {
      const savedOrder = readSavedOrder();

      if (savedOrder) {
        setOrder(savedOrder);
      }

      setVisibleWidgetIds(readVisibleWidgetIds());
    });

    return () => window.cancelAnimationFrame(frameId);
  }, []);

  useEffect(() => {
    if (!expandedWidgetId) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    return () => {
      document.body.style.overflow = previousOverflow;
    };
  }, [expandedWidgetId]);

  function handleDragEnd({ active, over }: DragEndEvent) {
    if (!over || active.id === over.id) {
      return;
    }

    setOrder((currentOrder) => {
      const visibleOrder = currentOrder.filter((id) =>
        visibleWidgetIds.includes(id),
      );
      const oldIndex = visibleOrder.indexOf(active.id as DashboardWidgetId);
      const newIndex = visibleOrder.indexOf(over.id as DashboardWidgetId);

      if (oldIndex === -1 || newIndex === -1) {
        return currentOrder;
      }

      const nextVisibleOrder = arrayMove(visibleOrder, oldIndex, newIndex);
      let visibleIndex = 0;
      const nextOrder = currentOrder.map((id) =>
        visibleWidgetIds.includes(id) ? nextVisibleOrder[visibleIndex++] : id,
      );
      saveOrder(nextOrder);
      return nextOrder;
    });
  }

  const visibleOrder = order.filter((id) => visibleWidgetIds.includes(id));

  if (visibleOrder.length === 0) {
    return <NoVisibleWidgets />;
  }

  return (
    <DndContext
      id="dashboard-widgets-dnd"
      sensors={sensors}
      collisionDetection={closestCenter}
      autoScroll={false}
      onDragEnd={handleDragEnd}
    >
      <SortableContext items={visibleOrder} strategy={rectSortingStrategy}>
        <section
          aria-label="서비스 위젯"
          className={`mt-8 grid min-h-0 flex-1 grid-cols-1 gap-5 ${
            visibleOrder.length === 1 ? "" : "md:grid-cols-2"
          }`}
        >
          {visibleOrder.map((id) => {
            const widget = DASHBOARD_WIDGET_BY_ID.get(id);
            return widget ? (
              <SortableWidget
                key={widget.id}
                widget={widget}
                onExpand={() => setExpandedWidgetId(widget.id)}
              />
            ) : null;
          })}
        </section>
      </SortableContext>

      {expandedWidgetId ? (
        <ExpandedWidget
          widget={DASHBOARD_WIDGET_BY_ID.get(expandedWidgetId)!}
          onClose={() => setExpandedWidgetId(null)}
        />
      ) : null}
    </DndContext>
  );
}

function SortableWidget({
  widget,
  onExpand,
}: {
  widget: DashboardWidget;
  onExpand: () => void;
}) {
  const {
    attributes,
    listeners,
    setNodeRef,
    transform,
    transition,
    isDragging,
  } = useSortable({ id: widget.id });

  return (
    <article
      ref={setNodeRef}
      style={{
        transform: CSS.Transform.toString(transform),
        transition: isDragging ? "none" : transition,
        zIndex: isDragging ? 10 : undefined,
      }}
      className={`relative min-h-0 border-2 border-line bg-surface p-5 shadow-[6px_6px_0_var(--theme-line)] ${
        isDragging
          ? "opacity-80 shadow-[10px_10px_0_var(--theme-highlight)]"
          : "transition-transform hover:-translate-y-0.5"
      }`}
    >
      <button
        type="button"
        aria-label={`${widget.name} 위젯 상세 보기`}
        onClick={onExpand}
        className="absolute inset-0 cursor-pointer"
      />

      <div className="flex items-start justify-between gap-4">
        <div>
          <span
            className="inline-block border-2 border-line px-2 py-1 font-mono text-[10px] font-black tracking-[0.16em] text-white"
            style={{ backgroundColor: widget.accent }}
          >
            {widget.eyebrow}
          </span>
          <h2 className="mt-3 font-mono text-2xl font-black tracking-[-0.05em]">
            {widget.name}
          </h2>
        </div>

        <button
          type="button"
          aria-label={`${widget.name} 위젯 이동`}
          className="relative z-10 grid size-10 shrink-0 cursor-grab touch-none place-items-center border-2 border-line bg-surface-subtle shadow-[3px_3px_0_var(--theme-line)] active:cursor-grabbing active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
          {...attributes}
          {...listeners}
        >
          <DragHandleIcon />
        </button>
      </div>

      <div className="mt-9 flex items-end justify-between gap-4 border-t-2 border-line pt-5">
        <div>
          <p className="text-sm font-bold text-content-muted">{widget.summary}</p>
          <p className="mt-1 text-xs text-content-subtle">{widget.detail}</p>
        </div>
        <strong className="font-mono text-5xl font-black tracking-[-0.08em]">
          {widget.value}
        </strong>
      </div>
    </article>
  );
}

function ExpandedWidget({
  widget,
  onClose,
}: {
  widget: DashboardWidget;
  onClose: () => void;
}) {
  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby={`${widget.id}-expanded-title`}
      className="fixed inset-0 z-50 overflow-y-auto bg-overlay p-3 sm:p-6"
    >
      <article className="mx-auto flex min-h-[calc(100vh-1.5rem)] max-w-7xl flex-col border-2 border-line bg-canvas p-5 shadow-[8px_8px_0_var(--theme-highlight)] sm:min-h-[calc(100vh-3rem)] sm:p-8">
        <header className="flex items-start justify-between gap-5 border-b-2 border-line pb-6">
          <div>
            <span
              className="inline-block border-2 border-line px-2 py-1 font-mono text-[10px] font-black tracking-[0.16em] text-white"
              style={{ backgroundColor: widget.accent }}
            >
              {widget.eyebrow}
            </span>
            <h2
              id={`${widget.id}-expanded-title`}
              className="mt-3 font-mono text-3xl font-black tracking-[-0.06em] sm:text-5xl"
            >
              {widget.name} 상세 정보
            </h2>
            <p className="mt-3 text-sm text-content-muted">
              연결된 {widget.name}의 주요 활동과 현재 상태를 확인하세요.
            </p>
          </div>

          <button
            type="button"
            aria-label={`${widget.name} 상세 화면 닫기`}
            onClick={onClose}
            className="grid size-11 shrink-0 place-items-center border-2 border-line bg-surface shadow-[3px_3px_0_var(--theme-line)] active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
          >
            <CloseIcon />
          </button>
        </header>

        <div className="grid flex-1 gap-6 py-6 lg:grid-cols-[minmax(0,1fr)_minmax(20rem,0.8fr)]">
          <section aria-label={`${widget.name} 주요 지표`}>
            <h3 className="font-mono text-sm font-black tracking-[0.12em] text-content-muted">
              CURRENT STATUS
            </h3>
            <div className="mt-4 grid gap-4 sm:grid-cols-3">
              {widget.metrics.map((metric) => (
                <div
                  key={metric.label}
                  className="border-2 border-line bg-surface p-5 shadow-[4px_4px_0_var(--theme-line)]"
                >
                  <p className="text-sm font-bold text-content-muted">
                    {metric.label}
                  </p>
                  <strong className="mt-3 block font-mono text-5xl font-black tracking-[-0.08em]">
                    {metric.value}
                  </strong>
                </div>
              ))}
            </div>
          </section>

          <section aria-label={`${widget.name} 최근 활동`}>
            <h3 className="font-mono text-sm font-black tracking-[0.12em] text-content-muted">
              RECENT ACTIVITY
            </h3>
            <ul className="mt-4 divide-y-2 divide-line border-2 border-line bg-surface">
              {widget.activities.map((activity, index) => (
                <li key={activity} className="flex items-start gap-4 p-4">
                  <span className="font-mono text-xs font-black text-accent">
                    {String(index + 1).padStart(2, "0")}
                  </span>
                  <span className="text-sm font-bold leading-6">{activity}</span>
                </li>
              ))}
            </ul>
          </section>
        </div>

        <footer className="flex flex-wrap justify-end gap-3 border-t-2 border-line pt-5">
          {widget.id === "notion" ? (
            <MeetingTemplateMenu templates={notionMeetingTemplates} />
          ) : null}
          {/* TODO(S15P11A502-68): 서비스별 연동 페이지가 확정되면 이동 동작을 연결한다. */}
          <button
            type="button"
            className="border-2 border-line bg-highlight px-5 py-3 font-mono text-sm font-black shadow-[4px_4px_0_var(--theme-line)]"
          >
            {widget.name}로 이동
          </button>
        </footer>
      </article>
    </div>
  );
}

function CloseIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="square"
      className="size-5"
    >
      <path d="m6 6 12 12M18 6 6 18" />
    </svg>
  );
}

function DragHandleIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="currentColor"
      className="size-5"
    >
      <circle cx="8" cy="6" r="1.5" />
      <circle cx="16" cy="6" r="1.5" />
      <circle cx="8" cy="12" r="1.5" />
      <circle cx="16" cy="12" r="1.5" />
      <circle cx="8" cy="18" r="1.5" />
      <circle cx="16" cy="18" r="1.5" />
    </svg>
  );
}

function NoVisibleWidgets() {
  return (
    <section className="mt-8 flex min-h-80 flex-col items-center justify-center border-2 border-dashed border-line bg-surface px-6 py-12 text-center shadow-[6px_6px_0_var(--theme-line)]">
      <span
        aria-hidden="true"
        className="grid size-16 place-items-center border-2 border-line bg-highlight font-mono text-3xl font-black shadow-[4px_4px_0_var(--theme-line)]"
      >
        0
      </span>
      <h2 className="mt-7 font-mono text-2xl font-black tracking-[-0.04em]">
        표시 중인 위젯이 없습니다
      </h2>
      <p className="mt-3 max-w-md text-sm leading-6 text-content-muted">
        대시보드 관리에서 연동된 도구를 선택하면 위젯을 다시 표시할 수
        있습니다.
      </p>
      <Link
        href="/settings/dashboard"
        className="mt-7 inline-flex h-12 items-center justify-center border-2 border-line bg-line px-6 font-mono text-sm font-black text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent-bright active:translate-x-1 active:translate-y-1 active:shadow-none"
      >
        표시할 위젯 선택하기
      </Link>
    </section>
  );
}

function readSavedOrder(): DashboardWidgetId[] | null {
  try {
    const savedValue =
      window.localStorage.getItem(STORAGE_KEY) ??
      window.localStorage.getItem(LEGACY_STORAGE_KEY);
    const parsed: unknown = JSON.parse(savedValue ?? "null");

    if (
      !Array.isArray(parsed) ||
      parsed.length !== DEFAULT_WIDGET_ORDER.length ||
      new Set(parsed).size !== DEFAULT_WIDGET_ORDER.length ||
      !parsed.every((id) =>
        DEFAULT_WIDGET_ORDER.includes(id as DashboardWidgetId),
      )
    ) {
      return null;
    }

    if (window.localStorage.getItem(STORAGE_KEY) === null) {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(parsed));
    }

    return parsed as DashboardWidgetId[];
  } catch {
    return null;
  }
}

function saveOrder(order: DashboardWidgetId[]) {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(order));
  } catch {
    // Storage may be unavailable in private browsing or restricted environments.
  }
}
