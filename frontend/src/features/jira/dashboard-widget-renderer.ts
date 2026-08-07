import type { DashboardWidgetRenderer } from "@/features/dashboard/dashboard-widget-renderers";
import { JiraDashboardWidgetActions } from "@/features/jira/components/JiraDashboardWidgetActions";
import { JiraDashboardWidgetContent } from "@/features/jira/components/JiraDashboardWidgetContent";
import { JiraDetailWidgetContent } from "@/features/jira/components/JiraDetailWidgetContent";
import { JiraIssuePreviewContent } from "@/features/jira/components/JiraIssuePreviewContent";

export const jiraDashboardWidgetRenderer = {
  compact: JiraDashboardWidgetContent,
  detail: JiraDetailWidgetContent,
  issuePreview: JiraIssuePreviewContent,
  detailNavigation: JiraDashboardWidgetActions,
  detailModal: {
    panelClassName:
      "h-[calc(100dvh-1.5rem)] max-w-6xl sm:h-[min(85dvh,46rem)]",
    headerClassName: "px-4 py-2.5 sm:px-5",
    bodyClassName:
      "overflow-y-auto px-3 sm:px-4 lg:overflow-hidden",
  },
} satisfies DashboardWidgetRenderer;
