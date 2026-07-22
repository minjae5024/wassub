import { DashboardWidgets } from "@/features/dashboard/components/DashboardWidgets";

export default function DashboardPage() {
  return (
    <main>
      <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-[#d84a18]">
        Dashboard / 02
      </p>
      <h1 className="mt-3 font-mono text-4xl font-black tracking-[-0.06em]">
        대시보드
      </h1>
      <p className="mt-3 max-w-2xl text-sm leading-6 text-[#615e56]">
        연결된 협업 도구의 주요 정보를 한눈에 확인하세요. 상단의 이동
        핸들을 드래그하면 위젯 순서를 바꿀 수 있습니다.
      </p>

      <DashboardWidgets />
    </main>
  );
}
