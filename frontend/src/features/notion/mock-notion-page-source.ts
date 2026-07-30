import type {
  NotionPageSource,
  NotionPageSummary,
} from "@/features/notion/notion-widget-model";

const MOCK_NOTION_PAGES: readonly NotionPageSummary[] = [
  {
    id: "page-team-notice",
    title: "팀 공지사항",
    path: ["WASSUB", "팀 운영"],
    icon: "📢",
    url: "https://www.notion.so/",
  },
  {
    id: "page-sprint-plan",
    title: "Sprint 3 계획",
    path: ["WASSUB", "프로젝트"],
    icon: "🗓️",
    url: "https://www.notion.so/",
  },
  {
    id: "page-api-spec",
    title: "API 명세",
    path: ["WASSUB", "개발 문서"],
    icon: "📚",
    url: "https://www.notion.so/",
  },
  {
    id: "page-team-rules",
    title: "팀 컨벤션",
    path: ["WASSUB", "팀 운영"],
    icon: "📌",
    url: "https://www.notion.so/",
  },
  {
    id: "page-retrospective",
    title: "Sprint 회고",
    path: ["WASSUB", "회의록"],
    icon: "📝",
    url: "https://www.notion.so/",
  },
] as const;

export const mockNotionPageSource: NotionPageSource = {
  async listPages() {
    return MOCK_NOTION_PAGES;
  },
};
