import type { ComponentType } from "react";
import {
  DASHBOARD_WIDGET_RENDERER_BY_ID,
  type DashboardWidgetRenderer,
} from "@/features/dashboard/dashboard-widget-renderers";
import type { DashboardWidget } from "@/features/dashboard/widgets";

export type DashboardWidgetContentProps = {
  widget: DashboardWidget;
  initialIssueKey?: string;
  onOpenIssue?: (issueKey: string) => void;
};

export function CompactWidgetContent(props: DashboardWidgetContentProps) {
  const { widget } = props;
  const Content =
    getWidgetRenderer(widget).compact ?? DefaultCompactWidgetContent;

  return <Content {...props} />;
}

export function DetailWidgetContent(props: DashboardWidgetContentProps) {
  const { widget } = props;
  const Content =
    getWidgetRenderer(widget).detail ?? DefaultDetailWidgetContent;

  return <Content {...props} />;
}

export function IssuePreviewWidgetContent(
  props: DashboardWidgetContentProps,
) {
  const Preview = getWidgetRenderer(props.widget).issuePreview;

  return Preview ? <Preview {...props} /> : null;
}

export function DetailWidgetActions({ widget }: DashboardWidgetContentProps) {
  const Actions = getWidgetRenderer(widget).detailActions;

  return Actions ? <Actions widget={widget} /> : null;
}

export function DetailWidgetNavigation({
  widget,
}: DashboardWidgetContentProps) {
  const Navigation = getWidgetRenderer(widget).detailNavigation;

  return Navigation ? (
    <Navigation widget={widget} />
  ) : (
    <button
      type="button"
      className="border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
    >
      {widget.name}로 이동
    </button>
  );
}

function getWidgetRenderer(widget: DashboardWidget): DashboardWidgetRenderer {
  return DASHBOARD_WIDGET_RENDERER_BY_ID[widget.id] ?? {};
}

export function isWidgetExpandable(widget: DashboardWidget): boolean {
  return getWidgetRenderer(widget).expandable !== false;
}

export function hasWidgetIssuePreview(widget: DashboardWidget): boolean {
  return Boolean(getWidgetRenderer(widget).issuePreview);
}

export function getWidgetDetailModalLayout(widget: DashboardWidget) {
  return getWidgetRenderer(widget).detailModal;
}

function DefaultCompactWidgetContent({
  widget,
}: DashboardWidgetContentProps) {
  return (
    <div className="mt-9 flex items-end justify-between gap-4 border-t-2 border-line pt-5">
      <div>
        <p className="text-sm font-bold text-content-muted">{widget.summary}</p>
        <p className="mt-1 text-xs text-content-subtle">{widget.detail}</p>
      </div>
      <strong className="font-mono text-5xl font-black tracking-[-0.08em]">
        {widget.value}
      </strong>
    </div>
  );
}

function DefaultDetailWidgetContent({
  widget,
}: DashboardWidgetContentProps) {
  return (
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
  );
}

export type DashboardWidgetContentComponent =
  ComponentType<DashboardWidgetContentProps>;
