import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { NotionDashboardWidgetActions } from "@/features/notion/components/NotionDashboardWidgetActions";

export const notionDashboardWidgetRenderer = {
  detailActions: NotionDashboardWidgetActions,
} satisfies DashboardWidgetRenderer;
