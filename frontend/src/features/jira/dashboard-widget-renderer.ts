import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { JiraDashboardWidgetActions } from "@/features/jira/components/JiraDashboardWidgetActions";
import { JiraDashboardWidgetContent } from "@/features/jira/components/JiraDashboardWidgetContent";
import { JiraDetailWidgetContent } from "@/features/jira/components/JiraDetailWidgetContent";

export const jiraDashboardWidgetRenderer = {
  compact: JiraDashboardWidgetContent,
  detail: JiraDetailWidgetContent,
  detailActions: JiraDashboardWidgetActions,
} satisfies DashboardWidgetRenderer;
