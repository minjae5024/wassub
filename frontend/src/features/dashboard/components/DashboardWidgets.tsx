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
import { useEffect, useState, type ReactNode } from "react";
import { MeetingTemplateMenu } from "@/features/notion/components/MeetingTemplateMenu";

const STORAGE_KEY = "syncly.dashboard.widget-order";

const notionMeetingTemplates = [
  { id: "daily-scrum", name: "데일리 스크럼" },
  { id: "sprint-planning", name: "스프린트 계획 회의" },
  { id: "retrospective", name: "스프린트 회고" },
] as const;

const widgets = [
  {
    id: "jira",
    name: "Jira",
    eyebrow: "SPRINT",
    accent: "#2684ff",
    summary: "진행 중인 이슈",
    value: "12",
    detail: "이번 스프린트 · 완료 8개",
    metrics: [
      { label: "완료", value: "8" },
      { label: "진행 중", value: "12" },
      { label: "검토 대기", value: "5" },
    ],
    activities: [
      "로그인 화면 API 연동 · 진행 중",
      "대시보드 테마 설정 · 완료",
      "사용자 알림 정책 정리 · 검토 대기",
    ],
  },
  {
    id: "gitlab",
    name: "GitLab",
    eyebrow: "REPOSITORY",
    accent: "#fc6d26",
    summary: "열린 Merge Request",
    value: "4",
    detail: "오늘 새 커밋 7개",
    metrics: [
      { label: "열린 MR", value: "4" },
      { label: "리뷰 대기", value: "2" },
      { label: "오늘 커밋", value: "7" },
    ],
    activities: [
      "feature/theme-settings · 파이프라인 통과",
      "feature/dashboard-widget · 리뷰 대기",
      "develop · 12분 전 업데이트",
    ],
  },
  {
    id: "notion",
    name: "Notion",
    eyebrow: "DOCUMENTS",
    accent: "#111111",
    summary: "최근 업데이트",
    value: "6",
    detail: "회의록 외 5개 문서",
    metrics: [
      { label: "최근 업데이트", value: "6" },
      { label: "공유 문서", value: "18" },
      { label: "이번 주 작성", value: "4" },
    ],
    activities: [
      "7월 4주차 스크럼 회의록",
      "통합 대시보드 화면 정책",
      "외부 서비스 연동 체크리스트",
    ],
  },
  {
    id: "mattermost",
    name: "Mattermost",
    eyebrow: "MESSAGES",
    accent: "#0058cc",
    summary: "읽지 않은 멘션",
    value: "3",
    detail: "팀 공지 1건",
    metrics: [
      { label: "읽지 않은 멘션", value: "3" },
      { label: "팀 공지", value: "1" },
      { label: "활성 채널", value: "8" },
    ],
    activities: [
      "town-square · 프로젝트 일정 공지",
      "frontend · 위젯 상세 화면 논의",
      "random · 오늘의 팀 소식",
    ],
  },
] as const;

type WidgetId = (typeof widgets)[number]["id"];
type Widget = (typeof widgets)[number];

const defaultOrder: WidgetId[] = widgets.map((widget) => widget.id);
const widgetById = new Map<WidgetId, Widget>(
  widgets.map((widget) => [widget.id, widget]),
);

export function DashboardWidgets() {
  const [order, setOrder] = useState<WidgetId[]>(defaultOrder);
  const [expandedWidgetId, setExpandedWidgetId] = useState<WidgetId | null>(
    null,
  );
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
      const oldIndex = currentOrder.indexOf(active.id as WidgetId);
      const newIndex = currentOrder.indexOf(over.id as WidgetId);

      if (oldIndex === -1 || newIndex === -1) {
        return currentOrder;
      }

      const nextOrder = arrayMove(currentOrder, oldIndex, newIndex);
      saveOrder(nextOrder);
      return nextOrder;
    });
  }

  return (
    <DndContext
      id="dashboard-widgets-dnd"
      sensors={sensors}
      collisionDetection={closestCenter}
      onDragEnd={handleDragEnd}
    >
      <SortableContext items={order} strategy={rectSortingStrategy}>
        <section
          aria-label="서비스 위젯"
          className="mt-8 grid grid-cols-1 gap-5 md:grid-cols-2"
        >
          {order.map((id) => {
            const widget = widgetById.get(id);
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
          widget={widgetById.get(expandedWidgetId)!}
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
  widget: Widget;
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
      className={`relative min-h-64 border-2 border-line bg-surface p-5 shadow-[6px_6px_0_var(--theme-line)] ${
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
  widget: Widget;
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

function readSavedOrder(): WidgetId[] | null {
  try {
    const parsed: unknown = JSON.parse(
      window.localStorage.getItem(STORAGE_KEY) ?? "null",
    );

    if (
      !Array.isArray(parsed) ||
      parsed.length !== defaultOrder.length ||
      new Set(parsed).size !== defaultOrder.length ||
      !parsed.every((id) => defaultOrder.includes(id as WidgetId))
    ) {
      return null;
    }

    return parsed as WidgetId[];
  } catch {
    return null;
  }
}

function saveOrder(order: WidgetId[]) {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(order));
  } catch {
    // Storage may be unavailable in private browsing or restricted environments.
  }
}
