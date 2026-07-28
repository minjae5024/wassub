import type { ReactNode } from "react";

const JIRA_ISSUE_TEMPLATES = [
  { id: "story", name: "사용자 스토리" },
  { id: "task", name: "일반 작업" },
  { id: "bug", name: "버그 리포트" },
] as const;

export function JiraDashboardWidgetActions() {
  return (
    <div className="group relative">
      <button
        type="button"
        aria-haspopup="menu"
        className="flex items-center gap-1.5 border-2 border-line bg-surface px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] transition-colors hover:bg-surface-subtle focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent sm:text-xs"
      >
        템플릿 생성
        <ChevronDownIcon />
      </button>

      <div className="invisible absolute right-0 top-full z-30 w-56 translate-y-1 pt-2 opacity-0 transition-[opacity,transform,visibility] group-hover:visible group-hover:translate-y-0 group-hover:opacity-100 group-focus-within:visible group-focus-within:translate-y-0 group-focus-within:opacity-100">
        <div className="border-2 border-line bg-surface shadow-[4px_4px_0_var(--theme-line)]">
          <p className="border-b-2 border-line px-4 py-3 font-mono text-xs font-black tracking-[0.1em] text-content-muted">
            Jira 이슈 템플릿
          </p>
          <ul role="menu" aria-label="Jira 이슈 템플릿">
            {JIRA_ISSUE_TEMPLATES.map((template) => (
              <li key={template.id} role="none">
                <button
                  type="button"
                  role="menuitem"
                  className="w-full px-4 py-3 text-left text-sm font-bold hover:bg-highlight focus:bg-highlight focus:outline-none"
                >
                  {template.name}
                </button>
              </li>
            ))}
            <li role="none" className="border-t-2 border-line">
              <button
                type="button"
                role="menuitem"
                className="flex w-full items-center gap-2 px-4 py-3 text-left text-sm font-black text-accent hover:bg-surface-subtle focus:bg-surface-subtle focus:outline-none"
              >
                <PlusIcon />
                새 템플릿 추가
              </button>
            </li>
          </ul>
        </div>
      </div>
    </div>
  );
}

function ChevronDownIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-3"
    >
      <path d="m7 10 5 5 5-5" />
    </svg>
  );
}

function PlusIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4"
    >
      <path d="M12 5v14M5 12h14" />
    </svg>
  );
}
