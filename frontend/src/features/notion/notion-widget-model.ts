export type NotionShortcutKind = "notice" | "favorite";

export type NotionPageSummary = {
  id: string;
  title: string;
  path: readonly string[];
  icon: string;
  url: string;
};

export type NotionShortcut = NotionPageSummary & {
  displayName: string;
};

export type NotionTemplate = {
  id: string;
  displayName: string;
  content: string;
};

export type NotionPageSource = {
  listPages: () => Promise<readonly NotionPageSummary[]>;
};
