import { TeamGuidelines } from "@/features/guidelines/components/TeamGuidelines";

export default function GuidelinesPage() {
  return (
    <main className="mx-auto w-full max-w-6xl font-mono">
      <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
        Team Guide / 03
      </p>
      <div className="mt-3 flex flex-col gap-5 border-b-2 border-line pb-8 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <h1 className="font-mono text-4xl font-black tracking-[-0.06em]">
            팀 가이드
          </h1>
          <p className="mt-3 max-w-2xl font-sans text-sm leading-6 text-content-muted">
            함께 작업할 때 필요한 기준을 한곳에서 확인하세요. 각 블록은
            복사하고 수정하기 쉬운 Markdown 형식으로 정리되어 있습니다.
          </p>
        </div>
        <p className="w-fit border-2 border-line bg-highlight px-3 py-2 font-mono text-xs font-black shadow-[3px_3px_0_var(--theme-line)]">
          4 GUIDELINES
        </p>
      </div>

      <TeamGuidelines />
    </main>
  );
}
