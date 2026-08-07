import { DEFAULT_WIDGET_ORDER, type DashboardWidgetId } from "./widgets";

const VISIBILITY_STORAGE_KEY = "wassub.dashboard.visible-widgets";
const LEGACY_VISIBILITY_STORAGE_KEY = "syncly.dashboard.visible-widgets";

export function readVisibleWidgetIds(): DashboardWidgetId[] {
  try {
    const savedValue =
      window.localStorage.getItem(VISIBILITY_STORAGE_KEY) ??
      window.localStorage.getItem(LEGACY_VISIBILITY_STORAGE_KEY);
    const parsed: unknown = JSON.parse(savedValue ?? "null");

    if (
      !Array.isArray(parsed) ||
      new Set(parsed).size !== parsed.length ||
      !parsed.every((id) => DEFAULT_WIDGET_ORDER.includes(id as DashboardWidgetId))
    ) {
      return DEFAULT_WIDGET_ORDER;
    }

    if (window.localStorage.getItem(VISIBILITY_STORAGE_KEY) === null) {
      window.localStorage.setItem(VISIBILITY_STORAGE_KEY, JSON.stringify(parsed));
    }

    return parsed as DashboardWidgetId[];
  } catch {
    return DEFAULT_WIDGET_ORDER;
  }
}

export function saveVisibleWidgetIds(widgetIds: DashboardWidgetId[]) {
  try {
    window.localStorage.setItem(
      VISIBILITY_STORAGE_KEY,
      JSON.stringify(widgetIds),
    );
  } catch {
    // Storage may be unavailable in private browsing or restricted environments.
  }
}
