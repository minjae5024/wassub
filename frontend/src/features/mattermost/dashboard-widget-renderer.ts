import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { MattermostDashboardWidgetContent } from "@/features/mattermost/components/MattermostDashboardWidgetContent";

export const mattermostDashboardWidgetRenderer = {
  compact: MattermostDashboardWidgetContent,
  expandable: false,
} satisfies DashboardWidgetRenderer;
