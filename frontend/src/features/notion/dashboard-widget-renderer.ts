import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { NotionDashboardWidgetActions } from "@/features/notion/components/NotionDashboardWidgetActions";
import { NotionDetailSections } from "@/features/notion/components/NotionDetailSections";

export const notionDashboardWidgetRenderer = {
  detail: NotionDetailSections,
  detailActions: NotionDashboardWidgetActions,
} satisfies DashboardWidgetRenderer;
