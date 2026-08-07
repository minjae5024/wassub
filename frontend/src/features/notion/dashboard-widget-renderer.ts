import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { NotionDashboardWidgetContent } from "@/features/notion/components/NotionDashboardWidgetContent";

export const notionDashboardWidgetRenderer = {
  compact: NotionDashboardWidgetContent,
  expandable: false,
} satisfies DashboardWidgetRenderer;
