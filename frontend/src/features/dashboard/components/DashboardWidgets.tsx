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

const STORAGE_KEY = "syncly.dashboard.widget-order";

const widgets = [
  {
    id: "jira",
    name: "Jira",
    eyebrow: "SPRINT",
    accent: "#2684ff",
    summary: "진행 중인 이슈",
    value: "12",
    detail: "이번 스프린트 · 완료 8개",
  },
  {
    id: "gitlab",
    name: "GitLab",
    eyebrow: "REPOSITORY",
    accent: "#fc6d26",
    summary: "열린 Merge Request",
    value: "4",
    detail: "오늘 새 커밋 7개",
  },
  {
    id: "notion",
    name: "Notion",
    eyebrow: "DOCUMENTS",
    accent: "#111111",
    summary: "최근 업데이트",
    value: "6",
    detail: "회의록 외 5개 문서",
  },
  {
    id: "mattermost",
    name: "Mattermost",
    eyebrow: "MESSAGES",
    accent: "#0058cc",
    summary: "읽지 않은 멘션",
    value: "3",
    detail: "팀 공지 1건",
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
              <SortableWidget key={widget.id} widget={widget} />
            ) : null;
          })}
        </section>
      </SortableContext>
    </DndContext>
  );
}

function SortableWidget({ widget }: { widget: Widget }) {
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
        transition,
        zIndex: isDragging ? 10 : undefined,
      }}
      className={`relative min-h-64 border-2 border-line bg-surface p-5 shadow-[6px_6px_0_var(--theme-line)] ${
        isDragging ? "opacity-80 shadow-[10px_10px_0_var(--theme-highlight)]" : ""
      }`}
    >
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
          className="grid size-10 shrink-0 cursor-grab touch-none place-items-center border-2 border-line bg-surface-subtle shadow-[3px_3px_0_var(--theme-line)] active:cursor-grabbing active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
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
