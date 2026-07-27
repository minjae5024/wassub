import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { JiraDashboardWidgetContent } from "@/features/jira/components/JiraDashboardWidgetContent";

export const jiraDashboardWidgetRenderer = {
  compact: JiraDashboardWidgetContent,
} satisfies DashboardWidgetRenderer;
