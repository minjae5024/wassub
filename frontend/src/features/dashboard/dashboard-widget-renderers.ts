import type { DashboardWidgetContentComponent } from "@/features/dashboard/components/DashboardWidgetContent";
import type { DashboardWidgetId } from "@/features/dashboard/widgets";
import { gitLabDashboardWidgetRenderer } from "@/features/gitlab/dashboard-widget-renderer";
import { jiraDashboardWidgetRenderer } from "@/features/jira/dashboard-widget-renderer";
import { mattermostDashboardWidgetRenderer } from "@/features/mattermost/dashboard-widget-renderer";
import { notionDashboardWidgetRenderer } from "@/features/notion/dashboard-widget-renderer";

export type DashboardWidgetRenderer = {
  compact?: DashboardWidgetContentComponent;
  detail?: DashboardWidgetContentComponent;
  issuePreview?: DashboardWidgetContentComponent;
  detailActions?: DashboardWidgetContentComponent;
  detailNavigation?: DashboardWidgetContentComponent;
  detailModal?: {
    panelClassName?: string;
    headerClassName?: string;
    bodyClassName?: string;
  };
  expandable?: boolean;
};

export const DASHBOARD_WIDGET_RENDERER_BY_ID: Record<
  DashboardWidgetId,
  DashboardWidgetRenderer
> = {
  jira: jiraDashboardWidgetRenderer,
  gitlab: gitLabDashboardWidgetRenderer,
  notion: notionDashboardWidgetRenderer,
  mattermost: mattermostDashboardWidgetRenderer,
};
