import { DashboardEmptyState } from "@/features/dashboard/components/DashboardEmptyState";
import { DashboardWidgets } from "@/features/dashboard/components/DashboardWidgets";

type DashboardPageProps = {
  searchParams: Promise<{
    connected?: string | string[];
  }>;
};

export default async function DashboardPage({
  searchParams,
}: DashboardPageProps) {
  const { connected } = await searchParams;

  // TODO: MOCK_INTEGRATION_COUNT - 실제 사용자 연동 API가 준비되면
  // URL 파라미터 대신 API 응답의 connected 항목으로 교체하고 이 mock 로직을 제거합니다.
  const connectedCount = connected === "0" ? 0 : 4;

  return (
    <main className="flex h-full min-h-0 flex-col">
      <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
        Dashboard / 02
      </p>
      <h1 className="mt-3 font-mono text-4xl font-black tracking-[-0.06em]">
        대시보드
      </h1>
      <p className="mt-3 max-w-2xl text-sm leading-6 text-[#615e56]">
        {connectedCount === 0
          ? "협업 도구를 연결하면 팀의 작업 정보를 한곳에서 확인할 수 있습니다."
          : "연결된 협업 도구의 주요 정보를 한눈에 확인하세요. 상단의 이동 핸들을 드래그하면 위젯 순서를 바꿀 수 있습니다."}
      </p>

      {connectedCount === 0 ? <DashboardEmptyState /> : <DashboardWidgets />}
    </main>
  );
}
