"use client";

import { useEffect, useState, type ReactNode } from "react";
import {
  CompactWidgetContent,
  DetailWidgetActions,
  DetailWidgetContent,
  getWidgetDetailModalLayout,
  isWidgetExpandable,
} from "@/features/dashboard/components/DashboardWidgetContent";
import {
  DASHBOARD_WIDGET_BY_ID,
  type DashboardWidget,
  type DashboardWidgetId,
} from "@/features/dashboard/widgets";

const DASHBOARD_LAYOUT: {
  id: Extract<DashboardWidgetId, "jira" | "gitlab" | "notion">;
  className: string;
}[] = [
  {
    id: "jira",
    className: "min-h-0 md:row-span-2 md:col-start-1 md:row-start-1",
  },
  {
    id: "gitlab",
    className: "min-h-0 md:col-start-2 md:row-start-1",
  },
  {
    id: "notion",
    className: "min-h-0 md:col-start-2 md:row-start-2",
  },
];

export function DashboardWidgets() {
  const [expandedWidget, setExpandedWidget] = useState<{
    id: DashboardWidgetId;
    issueKey?: string;
  } | null>(null);

  useEffect(() => {
    if (!expandedWidget) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    return () => {
      document.body.style.overflow = previousOverflow;
    };
  }, [expandedWidget]);

  return (
    <>
      <section
        aria-label="서비스 위젯"
        className="grid h-full min-h-0 grid-cols-1 gap-4 overflow-y-auto pb-2 md:grid-cols-[minmax(0,3fr)_minmax(18rem,2fr)] md:grid-rows-2 md:overflow-hidden md:pb-0"
      >
        {DASHBOARD_LAYOUT.map(({ id, className }) => {
          const widget = DASHBOARD_WIDGET_BY_ID.get(id);
          const isExpandable = widget ? isWidgetExpandable(widget) : false;

          return widget ? (
            <DashboardWidgetCard
              key={id}
              widget={widget}
              className={className}
              onExpand={
                isExpandable
                  ? (issueKey) => setExpandedWidget({ id, issueKey })
                  : undefined
              }
            />
          ) : null;
        })}
      </section>

      {expandedWidget ? (
        <ExpandedWidget
          widget={DASHBOARD_WIDGET_BY_ID.get(expandedWidget.id)!}
          initialIssueKey={expandedWidget.issueKey}
          onClose={() => setExpandedWidget(null)}
        />
      ) : null}
    </>
  );
}

function DashboardWidgetCard({
  widget,
  className,
  onExpand,
}: {
  widget: DashboardWidget;
  className: string;
  onExpand?: (issueKey?: string) => void;
}) {
  return (
    <article
      aria-label={`${widget.name} 위젯`}
      role={onExpand ? "button" : undefined}
      tabIndex={onExpand ? 0 : undefined}
      onClick={() => onExpand?.()}
      onKeyDown={(event) => {
        if (onExpand && (event.key === "Enter" || event.key === " ")) {
          event.preventDefault();
          onExpand();
        }
      }}
      className={`relative flex min-w-0 flex-col border-2 border-line bg-surface shadow-[6px_6px_0_var(--theme-line)] focus-visible:outline-4 focus-visible:outline-offset-[-4px] focus-visible:outline-accent ${
        onExpand ? "cursor-pointer overflow-hidden" : "overflow-visible"
      } ${className}`}
    >
      <header
        className="flex shrink-0 items-center justify-between gap-3 border-b-2 border-line px-3.5 py-2 text-white"
        style={{ backgroundColor: widget.accent }}
      >
        <div className="flex min-w-0 items-center gap-2">
          <span
            aria-hidden="true"
            className="size-2.5 shrink-0 rotate-45 border border-white/70 bg-white"
          />
          <strong className="truncate font-mono text-xs font-black tracking-[-0.02em]">
            {widget.name}
          </strong>
        </div>
        <span className="shrink-0 font-mono text-[9px] font-black tracking-[0.14em] text-white/85">
          {widget.eyebrow}
        </span>
      </header>
      <div
        className={`min-h-0 min-w-0 flex-1 overflow-visible p-3.5 ${
          onExpand ? "md:overflow-hidden" : "md:overflow-visible"
        }`}
      >
        <CompactWidgetContent
          widget={widget}
          onOpenIssue={(issueKey) => onExpand?.(issueKey)}
        />
      </div>
    </article>
  );
}

function ExpandedWidget({
  widget,
  initialIssueKey,
  onClose,
}: {
  widget: DashboardWidget;
  initialIssueKey?: string;
  onClose: () => void;
}) {
  const detailModal = getWidgetDetailModalLayout(widget);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby={`${widget.id}-expanded-title`}
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
      className="fixed inset-0 z-50 overflow-hidden bg-overlay p-3 sm:p-6"
    >
      <article
        className={`mx-auto flex flex-col overflow-hidden border-2 border-line bg-canvas shadow-[8px_8px_0_var(--theme-highlight)] ${
          detailModal?.panelClassName ??
          "h-[calc(100dvh-1.5rem)] max-w-7xl sm:h-[calc(100dvh-3rem)]"
        }`}
      >
        <header
          className={`relative z-20 flex shrink-0 items-center justify-between gap-3 border-b-2 border-line bg-canvas ${
            detailModal?.headerClassName ?? "px-4 py-3 sm:px-6"
          }`}
        >
          <div className="flex min-w-0 items-center gap-3">
            <span
              className="hidden shrink-0 border-2 border-line px-2 py-1 font-mono text-[9px] font-black tracking-[0.14em] text-white sm:inline-block"
              style={{ backgroundColor: widget.accent }}
            >
              {widget.eyebrow}
            </span>
            <div className="min-w-0">
              <h2
                id={`${widget.id}-expanded-title`}
                className="truncate font-mono text-lg font-black tracking-[-0.04em] sm:text-xl"
              >
                {widget.name} 상세 정보
              </h2>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-2">
            <DetailWidgetActions widget={widget} />
            {/* TODO(S15P11A502-68): 서비스별 연동 페이지가 확정되면 이동 동작을 연결한다. */}
            {widget.id !== "jira" ? (
              <button
                type="button"
                className="border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
              >
                {widget.name}로 이동
              </button>
            ) : null}
            <button
              type="button"
              aria-label={`${widget.name} 상세 화면 닫기`}
              onClick={onClose}
              className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface shadow-[2px_2px_0_var(--theme-line)] active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
            >
              <CloseIcon />
            </button>
          </div>
        </header>

        <div
          className={`min-h-0 flex-1 overscroll-contain ${
            detailModal?.bodyClassName ??
            "overflow-y-auto px-4 sm:px-6"
          }`}
        >
          <DetailWidgetContent
            widget={widget}
            initialIssueKey={initialIssueKey}
          />
        </div>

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
