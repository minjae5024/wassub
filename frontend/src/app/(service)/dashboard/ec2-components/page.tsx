import { AgentMetricsPanel } from "@/features/agent/components/AgentMetricsPanel";

export default function Ec2ComponentsPage() {
  return (
    <main className="mx-auto w-full max-w-5xl">
      <header className="mb-6">
        <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
          EC2 monitoring
        </p>
        <h1 className="mt-2 font-mono text-3xl font-black tracking-[-0.05em]">
          서버 리소스 모니터링
        </h1>
        <p className="mt-2 text-sm text-content-muted">
          EC2에 설치한 수집 에이전트가 60초마다 보내는 시스템 메트릭과 컨테이너
          상태입니다.
        </p>
      </header>
      <AgentMetricsPanel />
    </main>
  );
}
