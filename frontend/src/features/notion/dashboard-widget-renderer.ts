import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { NotionDashboardWidgetContent } from "@/features/notion/components/NotionDashboardWidgetContent";
import { NotionDashboardWidgetActions } from "@/features/notion/components/NotionDashboardWidgetActions";
import { NotionDetailSections } from "@/features/notion/components/NotionDetailSections";

export const notionDashboardWidgetRenderer = {
  compact: NotionDashboardWidgetContent,
  detail: NotionDetailSections,
  detailActions: NotionDashboardWidgetActions,
} satisfies DashboardWidgetRenderer;
