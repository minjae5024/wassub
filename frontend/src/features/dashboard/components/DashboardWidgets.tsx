"use client";

import { useEffect, useState, type ReactNode } from "react";
import {
  CompactWidgetContent,
  DetailWidgetActions,
  DetailWidgetContent,
  DetailWidgetNavigation,
  getWidgetDetailModalLayout,
  hasWidgetIssuePreview,
  isWidgetExpandable,
  IssuePreviewWidgetContent,
} from "@/features/dashboard/components/DashboardWidgetContent";
import {
  DASHBOARD_WIDGET_BY_ID,
  type DashboardWidget,
  type DashboardWidgetId,
} from "@/features/dashboard/widgets";
import { TOUR_TARGETS } from "@/features/onboarding/model/tour-targets";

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
  } | null>(null);
  const [issuePreview, setIssuePreview] = useState<{
    id: DashboardWidgetId;
    issueKey: string;
  } | null>(null);

  useEffect(() => {
    if (!expandedWidget && !issuePreview) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";

    return () => {
      document.body.style.overflow = previousOverflow;
    };
  }, [expandedWidget, issuePreview]);

  return (
    <>
      <section
        data-tour={TOUR_TARGETS.dashboard}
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
                isExpandable ? () => setExpandedWidget({ id }) : undefined
              }
              onOpenIssue={(issueKey) => {
                if (hasWidgetIssuePreview(widget)) {
                  setIssuePreview({ id, issueKey });
                  return;
                }
                if (isExpandable) setExpandedWidget({ id });
              }}
            />
          ) : null;
        })}
      </section>

      {expandedWidget ? (
        <ExpandedWidget
          widget={DASHBOARD_WIDGET_BY_ID.get(expandedWidget.id)!}
          onClose={() => setExpandedWidget(null)}
        />
      ) : null}

      {issuePreview ? (
        <IssuePreviewModal
          widget={DASHBOARD_WIDGET_BY_ID.get(issuePreview.id)!}
          issueKey={issuePreview.issueKey}
          onClose={() => setIssuePreview(null)}
        />
      ) : null}
    </>
  );
}

function DashboardWidgetCard({
  widget,
  className,
  onExpand,
  onOpenIssue,
}: {
  widget: DashboardWidget;
  className: string;
  onExpand?: () => void;
  onOpenIssue: (issueKey: string) => void;
}) {
  return (
    <article
      data-tour={getWidgetTourTarget(widget.id)}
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
        <CompactWidgetContent widget={widget} onOpenIssue={onOpenIssue} />
      </div>
    </article>
  );
}

function getWidgetTourTarget(widgetId: DashboardWidgetId) {
  if (widgetId === "jira") return TOUR_TARGETS.jiraWidget;
  if (widgetId === "gitlab") return TOUR_TARGETS.gitlabWidget;
  if (widgetId === "notion") return TOUR_TARGETS.notionWidget;
  return undefined;
}

function ExpandedWidget({
  widget,
  onClose,
}: {
  widget: DashboardWidget;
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
            <DetailWidgetNavigation widget={widget} />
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
          <DetailWidgetContent widget={widget} />
        </div>

      </article>
    </div>
  );
}

function IssuePreviewModal({
  widget,
  issueKey,
  onClose,
}: {
  widget: DashboardWidget;
  issueKey: string;
  onClose: () => void;
}) {
  useEffect(() => {
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [onClose]);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`${issueKey} 이슈 상세`}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      className="fixed inset-0 z-50 grid place-items-center overflow-y-auto bg-overlay p-5"
    >
      <div className="relative w-full max-w-2xl">
        <button
          type="button"
          autoFocus
          aria-label={`${issueKey} 이슈 팝업 닫기`}
          onClick={onClose}
          className="absolute -right-2 -top-2 z-10 grid size-9 place-items-center border-2 border-line bg-surface shadow-[2px_2px_0_var(--theme-line)] active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
        >
          <CloseIcon />
        </button>
        <IssuePreviewWidgetContent widget={widget} initialIssueKey={issueKey} />
      </div>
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
