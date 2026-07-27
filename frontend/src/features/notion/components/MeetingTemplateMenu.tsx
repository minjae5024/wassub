import type { ReactNode } from "react";

export type MeetingTemplate = {
  id: string;
  name: string;
};

type MeetingTemplateMenuProps = {
  templates: readonly MeetingTemplate[];
  placement?: "top" | "bottom";
};

export function MeetingTemplateMenu({
  templates,
  placement = "top",
}: MeetingTemplateMenuProps) {
  return (
    <div className="group relative">
      <button
        type="button"
        aria-haspopup="menu"
        className="flex items-center gap-2 border-2 border-line bg-surface px-5 py-3 font-mono text-sm font-black shadow-[4px_4px_0_var(--theme-line)] transition-colors hover:bg-surface-subtle focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      >
        회의 진행하기
        <ChevronUpIcon />
      </button>

      <div
        className={`invisible absolute right-0 z-10 w-64 translate-y-1 opacity-0 transition-[opacity,transform,visibility] group-hover:visible group-hover:translate-y-0 group-hover:opacity-100 group-focus-within:visible group-focus-within:translate-y-0 group-focus-within:opacity-100 ${
          placement === "bottom" ? "top-full pt-3" : "bottom-full pb-3"
        }`}
      >
        <div className="border-2 border-line bg-surface shadow-[4px_4px_0_var(--theme-line)]">
          <p className="border-b-2 border-line px-4 py-3 font-mono text-xs font-black tracking-[0.1em] text-content-muted">
            회의 템플릿 선택
          </p>
          <ul role="menu" aria-label="회의 템플릿">
            {templates.map((template) => (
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
            <li
              role="none"
              className={
                templates.length > 0 ? "border-t-2 border-line" : undefined
              }
            >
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

function ChevronUpIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      className="size-4"
    >
      <path d="m6 15 6-6 6 6" />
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
