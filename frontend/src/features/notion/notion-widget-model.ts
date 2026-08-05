export type NotionShortcutKind = "notice" | "favorite";

export type NotionPageSummary = {
  id: string;
  title: string;
  icon: string;
  url: string;
};

export type NotionShortcut = NotionPageSummary & {
  displayName: string;
};
