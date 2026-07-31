import type { JiraBoardResponse } from "@/features/jira/api/jira-api";

let cachedBoards: JiraBoardResponse[] | null = null;

export function getCachedJiraBoards() {
  return cachedBoards;
}

export function setCachedJiraBoards(boards: JiraBoardResponse[]) {
  cachedBoards = boards;
}
