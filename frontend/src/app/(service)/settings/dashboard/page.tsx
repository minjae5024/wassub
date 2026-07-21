export default function DashboardSettingsPage() {
  return (
    <div>
      <header className="border-b-2 border-black pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-[#d84a18]">
          Dashboard
        </p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">대시보드 관리</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-[#6b6b63]">
          대시보드에 표시할 정보와 화면 구성을 관리합니다.
        </p>
      </header>
      <div className="mt-8 border-2 border-dashed border-[#aaa79c] bg-[#fffdf4] px-5 py-12 text-center">
        <span className="inline-grid size-10 place-items-center border-2 border-black bg-[#ffcf33] text-lg font-black shadow-[3px_3px_0_#111]">
          +
        </span>
        <p className="mt-5 text-sm font-black">대시보드 설정 준비 중</p>
        <p className="mt-2 font-sans text-xs text-[#77746b]">
          위젯 표시 여부와 화면 구성 항목이 이곳에 표시됩니다.
        </p>
      </div>
    </div>
  );
}
