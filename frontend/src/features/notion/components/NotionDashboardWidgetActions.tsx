import { MeetingTemplateMenu } from "@/features/notion/components/MeetingTemplateMenu";

const notionMeetingTemplates = [
  { id: "daily-scrum", name: "데일리 스크럼" },
  { id: "sprint-planning", name: "스프린트 계획 회의" },
  { id: "retrospective", name: "스프린트 회고" },
] as const;

export function NotionDashboardWidgetActions() {
  return (
    <MeetingTemplateMenu
      templates={notionMeetingTemplates}
      placement="bottom"
      compact
    />
  );
}
