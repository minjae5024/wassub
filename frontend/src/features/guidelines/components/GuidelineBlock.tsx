type GuidelineBlockProps = {
  index: string;
  title: string;
  description: string;
  markdown: string;
  copyStatus: "idle" | "copied" | "error";
  onCopy: () => void;
};

export function GuidelineBlock({
  index,
  title,
  description,
  markdown,
  copyStatus,
  onCopy,
}: GuidelineBlockProps) {
  return (
    <section className="min-w-0 border-2 border-line bg-surface shadow-[8px_8px_0_var(--theme-line)]">
      <div className="flex flex-col gap-4 border-b-2 border-line bg-surface-subtle px-5 py-4 sm:flex-row sm:items-start sm:justify-between sm:px-6">
        <div className="flex items-start gap-4">
        <span className="grid size-9 shrink-0 place-items-center bg-line font-mono text-xs font-black text-on-strong">
          {index}
        </span>
        <div>
          <h2 className="font-mono text-lg font-black tracking-[-0.04em]">
            {title}
          </h2>
          <p className="mt-1 text-sm leading-6 text-content-muted">
            {description}
          </p>
        </div>
        </div>
        <div className="flex shrink-0 flex-col items-start gap-2 sm:items-end">
          <button
            type="button"
            onClick={onCopy}
            className="border-2 border-line bg-highlight px-4 py-2 font-mono text-xs font-black shadow-[3px_3px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-bright active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
          >
            {copyStatus === "copied" ? "복사 완료" : "Markdown 복사"}
          </button>
          <span
            aria-live="polite"
            className={`font-mono text-[11px] ${
              copyStatus === "error" ? "text-danger-content" : "text-content-subtle"
            }`}
          >
            {copyStatus === "copied"
              ? "클립보드에 저장했습니다."
              : copyStatus === "error"
                ? "복사하지 못했습니다. 다시 시도해주세요."
                : "블록 전체를 한 번에 복사합니다."}
          </span>
        </div>
      </div>
      <pre className="overflow-x-auto whitespace-pre-wrap break-words p-5 font-mono text-[13px] leading-6 text-content sm:p-6">
        <code>{markdown}</code>
      </pre>
    </section>
  );
}
