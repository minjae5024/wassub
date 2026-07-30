export const DASHBOARD_WIDGETS = [
  {
    id: "jira",
    name: "Jira",
    eyebrow: "SPRINT",
    accent: "#2684ff",
    summary: "진행 중인 이슈",
    value: "12",
    detail: "이번 스프린트 · 완료 8개",
    metrics: [
      { label: "완료", value: "8" },
      { label: "진행 중", value: "12" },
      { label: "검토 대기", value: "5" },
    ],
    activities: [
      "로그인 화면 API 연동 · 진행 중",
      "대시보드 테마 설정 · 완료",
      "사용자 알림 정책 정리 · 검토 대기",
    ],
  },
  {
    id: "gitlab",
    name: "GitLab",
    eyebrow: "REPOSITORY",
    accent: "#fc6d26",
    serviceUrl: "https://lab.ssafy.com/",
    summary: "열린 Merge Request",
    value: "4",
    detail: "오늘 새 커밋 7개",
    metrics: [
      { label: "열린 MR", value: "4" },
      { label: "리뷰 대기", value: "2" },
      { label: "오늘 커밋", value: "7" },
    ],
    activities: [
      "feature/theme-settings · 파이프라인 통과",
      "feature/dashboard-widget · 리뷰 대기",
      "develop · 12분 전 업데이트",
    ],
  },
  {
    id: "notion",
    name: "Notion",
    eyebrow: "DOCUMENTS",
    accent: "#111111",
    summary: "최근 업데이트",
    value: "6",
    detail: "회의록 외 5개 문서",
    metrics: [
      { label: "최근 업데이트", value: "6" },
      { label: "공유 문서", value: "18" },
      { label: "이번 주 작성", value: "4" },
    ],
    activities: [
      "7월 4주차 스크럼 회의록",
      "통합 대시보드 화면 정책",
      "외부 서비스 연동 체크리스트",
    ],
  },
  {
    id: "mattermost",
    name: "Mattermost",
    eyebrow: "MESSAGES",
    accent: "#0058cc",
    summary: "읽지 않은 멘션",
    value: "3",
    detail: "팀 공지 1건",
    metrics: [
      { label: "읽지 않은 멘션", value: "3" },
      { label: "팀 공지", value: "1" },
      { label: "활성 채널", value: "8" },
    ],
    activities: [
      "town-square · 프로젝트 일정 공지",
      "frontend · 위젯 상세 화면 논의",
      "random · 오늘의 팀 소식",
    ],
  },
] as const;

export type DashboardWidget = (typeof DASHBOARD_WIDGETS)[number];
export type DashboardWidgetId = DashboardWidget["id"];

export const DEFAULT_WIDGET_ORDER: DashboardWidgetId[] =
  DASHBOARD_WIDGETS.map((widget) => widget.id);

export const DASHBOARD_WIDGET_BY_ID = new Map<
  DashboardWidgetId,
  DashboardWidget
>(DASHBOARD_WIDGETS.map((widget) => [widget.id, widget]));
