const STORAGE_KEY = "wassub:jira:selected-board-id";

export function getSelectedJiraBoardId() {
  if (typeof window === "undefined") return null;
  const value = window.localStorage.getItem(STORAGE_KEY);
  if (value === null) return null;
  const boardId = Number(value);
  return Number.isSafeInteger(boardId) && boardId > 0 ? boardId : null;
}

export function setSelectedJiraBoardId(boardId: number) {
  window.localStorage.setItem(STORAGE_KEY, String(boardId));
}
