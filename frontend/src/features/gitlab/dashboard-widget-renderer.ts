import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { GitLabDashboardWidgetContent } from "@/features/gitlab/components/GitLabDashboardWidgetContent";

export const gitLabDashboardWidgetRenderer = {
  compact: GitLabDashboardWidgetContent,
} satisfies DashboardWidgetRenderer;
