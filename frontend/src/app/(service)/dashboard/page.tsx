import { DashboardEmptyState } from "@/features/dashboard/components/DashboardEmptyState";
import { DashboardProviders } from "@/features/dashboard/components/DashboardProviders";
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

  // TODO: MOCK_INTEGRATION_COUNT - 실제 연동 API가 준비되면 API 응답으로 교체합니다.
  const connectedCount = connected === "0" ? 0 : 4;

  return (
    <main className="flex h-full min-h-0 flex-col">
      {connectedCount === 0 ? (
        <DashboardEmptyState />
      ) : (
        <DashboardProviders>
          <DashboardWidgets />
        </DashboardProviders>
      )}
    </main>
  );
}
