"use client";

import { useEffect, useState } from "react";
import {
  readVisibleWidgetIds,
  saveVisibleWidgetIds,
} from "@/features/dashboard/widget-preferences";
import {
  DASHBOARD_WIDGETS,
  DEFAULT_WIDGET_ORDER,
  type DashboardWidgetId,
} from "@/features/dashboard/widgets";

export function DashboardWidgetSettings() {
  const [visibleWidgetIds, setVisibleWidgetIds] =
    useState<DashboardWidgetId[]>(DEFAULT_WIDGET_ORDER);

  useEffect(() => {
    const frameId = window.requestAnimationFrame(() => {
      setVisibleWidgetIds(readVisibleWidgetIds());
    });

    return () => window.cancelAnimationFrame(frameId);
  }, []);

  function toggleWidget(widgetId: DashboardWidgetId) {
    setVisibleWidgetIds((currentIds) => {
      const nextIds = currentIds.includes(widgetId)
        ? currentIds.filter((id) => id !== widgetId)
        : DEFAULT_WIDGET_ORDER.filter(
            (id) => currentIds.includes(id) || id === widgetId,
          );

      saveVisibleWidgetIds(nextIds);
      return nextIds;
    });
  }

  return (
    <div className="mt-8">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h3 className="text-base font-black">표시할 위젯</h3>
          <p className="mt-1 font-sans text-sm leading-6 text-content-muted">
            연동된 도구 중 대시보드에서 확인할 위젯을 선택하세요.
          </p>
        </div>
        <p className="text-xs font-black text-content-subtle" aria-live="polite">
          {visibleWidgetIds.length}개 표시 · 변경사항 자동 저장
        </p>
      </div>

      <fieldset className="mt-5 grid gap-4 sm:grid-cols-2">
        <legend className="sr-only">대시보드에 표시할 위젯 선택</legend>
        {DASHBOARD_WIDGETS.map((widget) => {
          const isVisible = visibleWidgetIds.includes(widget.id);

          return (
            <label
              key={widget.id}
              className={`flex cursor-pointer items-center justify-between gap-4 border-2 p-4 transition-transform hover:-translate-y-0.5 ${
                isVisible
                  ? "border-line bg-surface shadow-[4px_4px_0_var(--theme-line)]"
                  : "border-line-subtle bg-surface-subtle"
              }`}
            >
              <span className="flex min-w-0 items-center gap-3">
                <span
                  aria-hidden="true"
                  className="size-3 shrink-0 border border-line"
                  style={{ backgroundColor: widget.accent }}
                />
                <span>
                  <span className="block text-sm font-black">{widget.name}</span>
                  <span className="mt-1 block font-sans text-xs text-content-subtle">
                    연동됨
                  </span>
                </span>
              </span>

              <span className="relative shrink-0">
                <input
                  type="checkbox"
                  checked={isVisible}
                  onChange={() => toggleWidget(widget.id)}
                  className="peer sr-only"
                />
                <span className="block h-7 w-12 border-2 border-line bg-surface-subtle transition-colors peer-checked:bg-highlight peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-accent-bright" />
                <span className="absolute left-1 top-1 size-5 border-2 border-line bg-surface transition-transform peer-checked:translate-x-5" />
              </span>
            </label>
          );
        })}
      </fieldset>

      {visibleWidgetIds.length === 0 ? (
        <p className="mt-5 border-2 border-dashed border-line-subtle bg-canvas p-4 font-sans text-sm text-content-muted">
          현재 대시보드에 표시되는 위젯이 없습니다. 언제든 위 도구를 다시
          선택할 수 있습니다.
        </p>
      ) : null}
    </div>
  );
}
