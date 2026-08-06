export const TOUR_TARGETS = {
  dashboard: "dashboard",
  jiraWidget: "widget-jira",
  gitlabWidget: "widget-gitlab",
  notionWidget: "widget-notion",
  teamTools: "team-tools",
  settings: "settings",
} as const;

export type TourTarget = (typeof TOUR_TARGETS)[keyof typeof TOUR_TARGETS];

export function getTourTargetSelector(target: TourTarget) {
  return `[data-tour="${target}"]`;
}
