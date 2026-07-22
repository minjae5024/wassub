"use client";

import { useTheme } from "./ThemeProvider";
import { THEMES } from "./theme";

export function ThemeSettings() {
  const { theme, setTheme } = useTheme();

  return (
    <section aria-labelledby="theme-heading" className="mt-8">
      <div className="border-b-2 border-line pb-5">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">
          Appearance
        </p>
        <h3 id="theme-heading" className="mt-2 text-xl font-black">
          화면 테마
        </h3>
        <p className="mt-2 font-sans text-sm leading-6 text-content-muted">
          선택한 테마는 이 브라우저에 저장되어 다음 방문에도 유지됩니다.
        </p>
      </div>

      <div className="mt-5 grid gap-4 sm:grid-cols-2">
        {THEMES.map((option) => {
          const isSelected = theme === option.id;

          return (
            <button
              key={option.id}
              type="button"
              aria-pressed={isSelected}
              onClick={() => setTheme(option.id)}
              className={`border-2 p-4 text-left transition-all focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent-bright ${
                isSelected
                  ? "border-line bg-surface-subtle shadow-[4px_4px_0_var(--theme-accent-bright)]"
                  : "border-line-subtle bg-surface hover:border-line"
              }`}
            >
              <span className="flex items-center justify-between gap-3">
                <strong className="text-base font-black">{option.name}</strong>
                <span
                  aria-hidden="true"
                  className={`grid size-6 place-items-center border-2 border-line text-xs font-black ${
                    isSelected ? "bg-accent text-on-strong" : "bg-surface"
                  }`}
                >
                  {isSelected ? "✓" : ""}
                </span>
              </span>
              <span className="mt-3 flex gap-2" aria-hidden="true">
                {option.preview.map((color) => (
                  <span
                    key={color}
                    className="size-7 border-2 border-line"
                    style={{ backgroundColor: color }}
                  />
                ))}
              </span>
              <span className="mt-3 block font-sans text-xs leading-5 text-content-subtle">
                {option.description}
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
