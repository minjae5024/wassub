const STORAGE_KEY = "wassub:jira:selected-board-id";
export const JIRA_BOARD_SELECTION_CHANGED_EVENT =
  "wassub:jira-board-selection-changed";

export function getSelectedJiraBoardId() {
  if (typeof window === "undefined") return null;
  const value = window.localStorage.getItem(STORAGE_KEY);
  if (value === null) return null;
  const boardId = Number(value);
  return Number.isSafeInteger(boardId) && boardId > 0 ? boardId : null;
}

export function setSelectedJiraBoardId(boardId: number) {
  window.localStorage.setItem(STORAGE_KEY, String(boardId));
  window.dispatchEvent(
    new CustomEvent(JIRA_BOARD_SELECTION_CHANGED_EVENT, { detail: boardId }),
  );
}

export function clearSelectedJiraBoardId() {
  window.localStorage.removeItem(STORAGE_KEY);
  window.dispatchEvent(
    new CustomEvent(JIRA_BOARD_SELECTION_CHANGED_EVENT, { detail: null }),
  );
}
