export const THEME_STORAGE_KEY = "wassub.ui.theme";

export const THEMES = [
  {
    id: "paper",
    name: "Paper",
    description: "밝은 종이 질감과 선명한 포인트 색상을 사용합니다.",
    preview: ["#fffdf4", "#111111", "#ff6b35"],
  },
  {
    id: "midnight",
    name: "Midnight",
    description: "짙은 남색 배경과 민트·금색 포인트를 사용합니다.",
    preview: ["#101923", "#8ce8e0", "#f6bd55"],
  },
] as const;

export type ThemeId = (typeof THEMES)[number]["id"];

export function isThemeId(value: unknown): value is ThemeId {
  return THEMES.some((theme) => theme.id === value);
}
