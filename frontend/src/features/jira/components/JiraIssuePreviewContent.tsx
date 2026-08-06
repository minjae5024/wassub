import type { DashboardWidgetContentProps } from "@/features/dashboard/components/DashboardWidgetContent";
import { JiraDirectIssueDetail } from "@/features/jira/components/JiraDetailWidgetContent";

export function JiraIssuePreviewContent({
  initialIssueKey,
}: DashboardWidgetContentProps) {
  if (!initialIssueKey) return null;

  return <JiraDirectIssueDetail issueKey={initialIssueKey} />;
}
