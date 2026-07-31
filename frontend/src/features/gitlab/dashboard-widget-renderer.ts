import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { GitLabDashboardWidgetContent } from "@/features/gitlab/components/GitLabDashboardWidgetContent";
import { GitLabDashboardWidgetNavigation } from "@/features/gitlab/components/GitLabDashboardWidgetNavigation";
import { GitLabDetailWidgetContent } from "@/features/gitlab/components/GitLabDetailWidgetContent";

export const gitLabDashboardWidgetRenderer = {
  compact: GitLabDashboardWidgetContent,
  detail: GitLabDetailWidgetContent,
  detailNavigation: GitLabDashboardWidgetNavigation,
} satisfies DashboardWidgetRenderer;
