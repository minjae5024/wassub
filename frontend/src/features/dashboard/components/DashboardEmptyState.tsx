import Link from "next/link";

export function DashboardEmptyState() {
  return (
    <section
      aria-labelledby="dashboard-empty-title"
      className="mt-8 flex min-h-0 flex-1 flex-col items-center justify-center border-2 border-dashed border-black bg-white px-6 py-12 text-center shadow-[6px_6px_0_#111]"
    >
      <span
        aria-hidden="true"
        className="grid size-16 place-items-center border-2 border-black bg-[#ffcf33] font-mono text-3xl font-black text-black shadow-[4px_4px_0_#111]"
      >
        +
      </span>
      <h2
        id="dashboard-empty-title"
        className="mt-7 font-mono text-2xl font-black tracking-[-0.04em]"
      >
        아직 연결된 협업 도구가 없습니다
      </h2>
      <p className="mt-3 max-w-md text-sm leading-6 text-[#615e56]">
        Jira, GitLab, Notion 또는 Mattermost를 연결하고 팀의 작업 현황을
        대시보드에서 확인해 보세요.
      </p>
      <Link
        href="/settings/integrations"
        className="mt-7 inline-flex h-12 items-center justify-center border-2 border-black bg-black px-6 font-mono text-sm font-black text-white shadow-[4px_4px_0_#ff6b35] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#ff6b35] active:translate-x-1 active:translate-y-1 active:shadow-none"
      >
        협업 도구 연동하기
      </Link>
    </section>
  );
}
