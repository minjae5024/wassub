export default function IntegrationsSettingsPage() {
  return (
    <div>
      <header className="border-b-2 border-black pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-[#d84a18]">
          Integrations
        </p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">연동 관리</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-[#6b6b63]">
          외부 협업 서비스의 연결 상태와 연동 범위를 관리합니다.
        </p>
      </header>
      <div className="mt-8 border-2 border-dashed border-[#aaa79c] bg-[#fffdf4] px-5 py-12 text-center">
        <span className="inline-grid size-10 place-items-center border-2 border-black bg-[#ffcf33] text-lg font-black shadow-[3px_3px_0_#111]">
          +
        </span>
        <p className="mt-5 text-sm font-black">연동 서비스 설정 준비 중</p>
        <p className="mt-2 font-sans text-xs text-[#77746b]">
          Jira, GitLab, Notion, Mattermost 연결 항목이 이곳에 표시됩니다.
        </p>
      </div>
    </div>
  );
}
