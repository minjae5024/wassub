"use client";

import { useEffect, useState } from "react";
import {
  getAgentInstall,
  getAgentMetrics,
  METRIC_RANGES,
  type AgentContainer,
  type AgentHost,
  type AgentInstall,
  type AgentMetrics,
  type AgentStatus,
  type MetricPoint,
  type MetricRange,
} from "@/features/agent/api/agent-api";
import { ContainerList } from "@/features/agent/components/ContainerList";
import {
  MetricLineChart,
  type ChartMarker,
} from "@/features/agent/components/MetricLineChart";
import { MetricMeter } from "@/features/agent/components/MetricMeter";
import { HealthUptimeBar } from "@/features/agent/components/HealthUptimeBar";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

/** 화면이 열려 있는 동안 주기적으로 다시 불러온다. 수집 간격(60초)의 절반. */
const REFRESH_MS = 30_000;

const STATUS_LABEL: Record<AgentStatus, string> = {
  PENDING: "설치 대기",
  HEALTHY: "정상",
  DISCONNECTED: "연결 끊김",
};

/** range별 조회 구간(분). 시간축 라벨과 배포 마커 위치 계산에 쓴다. */
const RANGE_MINUTES: Record<MetricRange, number> = {
  "30m": 30,
  "1h": 60,
  "24h": 1_440,
};

export function AgentMetricsPanel() {
  const active = useActiveWorkspace();
  const workspaceId = active.workspace?.workspaceId ?? null;

  const [range, setRange] = useState<MetricRange>("1h");
  const [metrics, setMetrics] = useState<AgentMetrics | null>(null);
  const [install, setInstall] = useState<AgentInstall | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [copiedCommand, setCopiedCommand] = useState<string | null>(null);
  const [showGuide, setShowGuide] = useState(false);

  useEffect(() => {
    if (workspaceId === null) return;

    const controller = new AbortController();

    const load = async () => {
      try {
        const [metricsData, installData] = await Promise.all([
          getAgentMetrics(workspaceId, range, controller.signal),
          getAgentInstall(workspaceId, controller.signal),
        ]);
        setMetrics(metricsData);
        setInstall(installData);
        setError(null);
      } catch (cause) {
        if (cause instanceof DOMException && cause.name === "AbortError") return;
        setError(
          cause instanceof Error ? cause.message : "메트릭을 불러올 수 없습니다.",
        );
      } finally {
        setLoading(false);
      }
    };

    void load();
    const timer = setInterval(() => void load(), REFRESH_MS);
    return () => {
      controller.abort();
      clearInterval(timer);
    };
  }, [workspaceId, range]);

  if (active.status === "loading") {
    return <p className="text-sm text-content-muted">워크스페이스를 불러오는 중…</p>;
  }
  if (workspaceId === null) {
    return (
      <p className="border-2 border-dashed border-line p-4 text-sm text-content-muted">
        연결된 워크스페이스가 없습니다.
      </p>
    );
  }

  const copyToClipboard = async (textToCopy: string, key: string) => {
    await navigator.clipboard.writeText(textToCopy);
    setCopiedCommand(key);
    setTimeout(() => setCopiedCommand(null), 2000);
  };

  const points = metrics?.points ?? [];
  const labels = points.map((point) =>
    new Date(point.bucket).toLocaleTimeString("ko-KR", {
      hour: "2-digit",
      minute: "2-digit",
    }),
  );

  // 배포 마커: 컨테이너 생성 시각이 조회 구간 안에 있는 것만 표시한다.
  //
  // 기준점을 Date.now()가 아니라 마지막 포인트의 시각으로 잡는다. 렌더 중 현재
  // 시각을 읽으면 순수하지 않아 재렌더마다 마커가 미끄러지고(lint가 잡는다),
  // 무엇보다 선은 마지막 샘플에서 끝나는데 축만 현재까지 늘어나 마커와 그래프가
  // 어긋난다. 포인트가 없으면 기준점이 없으므로 마커도 그리지 않는다.
  const windowMs = RANGE_MINUTES[range] * 60_000;
  const windowEnd =
    points.length > 0 ? new Date(points[points.length - 1].bucket).getTime() : null;
  const deployMarkers =
    windowEnd === null
      ? []
      : toDeployMarkers(metrics?.containers ?? [], windowEnd - windowMs, windowEnd);

  const status = metrics?.status ?? install?.status ?? "PENDING";
  const latestHealth = latestOf(points, (point) => point.healthStatusCode);
  const latestLatency = latestOf(points, (point) => point.healthLatencyMs);

  const isPending = status === "PENDING";
  const shouldDisplayGuide = isPending || showGuide;

  return (
    <section className="space-y-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <StatusBadge status={status} />
          {/* 연결이 끊겨도 차트에는 과거 데이터가 남아 있어 "끊김"과 그래프가
              모순처럼 보인다. 경과 시간을 함께 적어 지금 보는 것이 언제 것인지
              분명히 한다. */}
          {metrics?.lastSeenAt ? (
            <span className="text-xs text-content-muted">
              마지막 수신 {new Date(metrics.lastSeenAt).toLocaleTimeString("ko-KR")}
              {status === "DISCONNECTED" ? " · 이후 데이터 없음" : ""}
            </span>
          ) : null}
          {install && !isPending ? (
            <button
              type="button"
              onClick={() => setShowGuide((prev) => !prev)}
              aria-expanded={showGuide}
              className="ml-2 border-2 border-line px-2 py-0.5 font-mono text-xs font-black uppercase tracking-[0.05em] transition-colors hover:bg-surface-subtle"
            >
              {showGuide ? "▲ 연동 가이드 접기" : "⚙️ 연동 가이드 (설치/삭제)"}
            </button>
          ) : null}
        </div>

        <div className="flex items-center gap-2">
          {/* 수집 구간이 짧으면 30m·1h·24h가 같은 그래프로 보인다 — 실제로 몇 분치가
              쌓였는지 알려주지 않으면 토글이 고장 난 것처럼 읽힌다. */}
          <span className="font-mono text-[10px] text-content-muted">
            {points.length > 0
              ? `${points.length}포인트 · 최근 ${formatWindow(RANGE_MINUTES[range])}`
              : "데이터 없음"}
          </span>
          <div className="flex border-2 border-line">
            {METRIC_RANGES.map((option) => (
              <button
                key={option}
                type="button"
                onClick={() => setRange(option)}
                aria-pressed={range === option}
                className={`px-3 py-1 font-mono text-xs font-black uppercase tracking-[0.1em] transition-colors ${
                  range === option
                    ? "bg-accent text-on-strong"
                    : "text-content-muted hover:text-content"
                }`}
              >
                {option}
              </button>
            ))}
          </div>
        </div>
      </header>

      {error ? (
        <p className="border-2 border-danger bg-danger-surface p-3 text-sm text-danger-content">
          {error}
        </p>
      ) : null}

      {shouldDisplayGuide && install ? (
        <div className="space-y-4 border-2 border-line bg-surface-subtle p-4">
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <p className="text-sm font-bold">📥 에이전트 설치 명령어</p>
              <span className="text-xs text-content-muted">
                설치 후 1분 내에 첫 데이터가 수신됩니다.
              </span>
            </div>
            <pre className="overflow-x-auto border-2 border-line bg-surface p-3 font-mono text-xs select-all">
              {install.installCommand}
            </pre>
            <button
              type="button"
              onClick={() => void copyToClipboard(install.installCommand, "install")}
              className="border-2 border-line px-3 py-1 font-mono text-xs font-black uppercase tracking-[0.1em] hover:bg-accent hover:text-on-strong"
            >
              {copiedCommand === "install" ? "설치 명령어 복사됨 ✓" : "설치 명령어 복사"}
            </button>
          </div>

          <div className="border-t border-line/40 pt-3 space-y-2">
            <p className="text-sm font-bold text-danger-content">🗑️ 에이전트 삭제 (언인스톨) 명령어</p>
            <pre className="overflow-x-auto border-2 border-line bg-surface p-3 font-mono text-xs select-all text-content-muted">
              {install.uninstallCommand}
            </pre>
            <button
              type="button"
              onClick={() => void copyToClipboard(install.uninstallCommand, "uninstall")}
              className="border-2 border-line px-3 py-1 font-mono text-xs font-black uppercase tracking-[0.1em] hover:bg-danger hover:text-on-strong"
            >
              {copiedCommand === "uninstall" ? "삭제 명령어 복사됨 ✓" : "삭제 명령어 복사"}
            </button>
          </div>
        </div>
      ) : null}

      {loading && !metrics ? (
        <p className="text-sm text-content-muted">불러오는 중…</p>
      ) : (
        <>
          {/* 1단 — 거의 안 변하는 값만 막대로. CPU·Load·네트워크는 아래 차트에
              헤더 숫자로 이미 나오므로 여기서 빼서 같은 숫자가 두 번 나오는 것을
              막는다. "움직이면 차트, 안 움직이면 막대"가 이 화면의 규칙이다. */}
          <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
            <MetricMeter
              label="Memory"
              percent={latestOf(points, (point) => point.memoryUsedPercent)}
              caption={usageCaption(
                latestOf(points, (point) => point.memoryUsedPercent),
                metrics?.host?.memoryTotalBytes ?? null,
              )}
            />
            <MetricMeter
              label="Disk"
              percent={latestOf(points, (point) => point.diskUsedPercent)}
              caption={usageCaption(
                latestOf(points, (point) => point.diskUsedPercent),
                metrics?.host?.diskTotalBytes ?? null,
              )}
            />
            <Stat
              label="Uptime"
              value={formatUptime(metrics?.uptimeSeconds ?? null)}
              caption={
                metrics?.logicalCpuCount ? `${metrics.logicalCpuCount} 코어` : undefined
              }
            />
            <Stat
              label="컨테이너"
              value={metrics?.containers.length ?? 0}
              caption={
                latestHealth === null
                  ? undefined
                  : `헬스 ${latestHealth}${latestLatency === null ? "" : ` · ${latestLatency}ms`}`
              }
            />
          </div>

          <HealthUptimeBar
            points={points}
            windowLabel={formatWindow(RANGE_MINUTES[range])}
          />

          {/* 2단 — 추세. 실제로 움직이는 3개만 남긴다. CPU는 부하의 결과,
              Load는 대기 줄, 네트워크는 트래픽 — 서로 다른 축이라 원인이 갈린다. */}
          <div className="grid gap-3 xl:grid-cols-3">
            <MetricLineChart
              label="CPU"
              unit="%"
              max={100}
              accent="var(--color-accent)"
              values={points.map((point) => point.cpuPercent)}
              labels={labels}
              markers={deployMarkers}
            />
            {/* Load는 코어 수가 기준선이다 — 코어 10개면 Load 10이 포화점이다.
                1m과 15m을 한 축에 겹쳐야 추세가 읽힌다: 1m이 15m보다 높으면 지금
                막 오른 것, 낮으면 회복 중이다. 차트 두 개로 나누면 눈이 왕복한다. */}
            <MetricLineChart
              label={[
                "Load",
                metrics?.logicalCpuCount ? `포화 ${metrics.logicalCpuCount}` : null,
                loadTrend(
                  latestOf(points, (point) => point.load1),
                  latestOf(points, (point) => point.load15),
                ),
              ]
                .filter(Boolean)
                .join(" · ")}
              unit=""
              accent="var(--color-success)"
              values={points.map((point) => point.load1)}
              labels={labels}
              markers={deployMarkers}
              compare={{
                label: "15m",
                values: points.map((point) => point.load15),
              }}
            />
            {/* In/Out을 한 축에 겹친다. 헤더 숫자는 In이지만 Out이 훨씬 클 수 있어
                라벨에 어느 쪽이 실선인지 명시한다 — 안 그러면 지배적인 점선을 보고
                헤더 숫자와 다르다고 읽는다. */}
            <MetricLineChart
              label="Network ─ In"
              unit="/s"
              accent="var(--color-accent-bright)"
              values={points.map((point) => point.networkRxBytesPerSec)}
              labels={labels}
              formatter={formatBytes}
              markers={deployMarkers}
              compare={{
                label: "Out",
                values: points.map((point) => point.networkTxBytesPerSec),
              }}
            />
          </div>

          {/* 3단 — 세부. 평소에는 접어둔다. 매번 보는 정보가 아니라 이상할 때
              펼치는 정보라서, 항상 펼쳐두면 위 두 단이 스크롤 밖으로 밀린다. */}
          <details className="border-2 border-line bg-surface">
            <summary className="cursor-pointer list-none px-3 py-2 font-mono text-xs font-black uppercase tracking-[0.1em] text-content-muted hover:bg-surface-subtle">
              ▸ 서버 사양 · 디스크 · 헬스체크 상세
            </summary>
            <div className="space-y-3 border-t-2 border-line p-3">
              {metrics?.host ? (
                <HostPanel host={metrics.host} />
              ) : (
                <p className="border-2 border-dashed border-line p-3 text-xs text-content-muted">
                  서버 사양은 에이전트 0.3.0부터 수집됩니다. 설치 명령어를 다시
                  실행하면 표시됩니다.
                </p>
              )}
              {/* 응답시간 선 그래프는 두지 않는다 — 헬스체크 uptime bar가 상태와
                  지연을 색으로 함께 보여주고, 정확한 ms는 막대 툴팁에 있다. */}
              <MetricLineChart
                label="Disk"
                unit="%"
                max={100}
                accent="var(--color-highlight)"
                values={points.map((point) => point.diskUsedPercent)}
                labels={labels}
              />
            </div>
          </details>

          <div>
            <h3 className="mb-2 font-mono text-xs font-black uppercase tracking-[0.15em] text-content-muted">
              Containers
            </h3>
            <ContainerList containers={metrics?.containers ?? []} />
          </div>
        </>
      )}
    </section>
  );
}

function StatusBadge({ status }: { status: AgentStatus }) {
  const tone =
    status === "HEALTHY"
      ? "bg-success text-on-strong"
      : status === "DISCONNECTED"
        ? "bg-danger text-on-strong"
        : "border-2 border-line text-content-muted";
  return (
    <span
      className={`px-2 py-0.5 font-mono text-[10px] font-black uppercase tracking-[0.1em] ${tone}`}
    >
      {STATUS_LABEL[status]}
    </span>
  );
}

/**
 * Load 추세. 지금 값만으로는 오르는 중인지 내리는 중인지 알 수 없다 —
 * 1m > 15m이면 방금 부하가 올라온 것이고, 반대면 회복 중이다.
 */
function loadTrend(load1: number | null, load15: number | null) {
  if (load1 === null || load15 === null) return "";
  if (load1 > load15 * 1.2) return "▲ 상승";
  if (load1 < load15 * 0.8) return "▼ 회복";
  return "= 유지";
}

/**
 * 호스트 사양·신원. 퍼센트 지표가 답하지 못하는 "이 서버가 무엇인가"를 보여준다.
 *
 * <p>IP·지리적 위치는 없다 — 에이전트가 공인 IP를 알려면 IMDS를 조회해야 하는데
 * 헬스체크 URL을 설치 인자로 고정해 SSRF를 피한 판단과 충돌한다.
 */
function HostPanel({ host }: { host: AgentHost }) {
  const os = [host.platform, host.platformVersion].filter(Boolean).join(" ");
  const rows: { label: string; value: string }[] = [
    { label: "Hostname", value: host.hostname },
    { label: "OS", value: os },
    { label: "Kernel", value: host.kernelVersion },
    { label: "Arch", value: host.kernelArch },
    { label: "CPU", value: host.cpuModel },
    {
      label: "Memory",
      value: host.memoryTotalBytes ? formatBytes(host.memoryTotalBytes) : "",
    },
    {
      label: "Disk",
      value: host.diskTotalBytes
        ? `${formatBytes(host.diskTotalBytes)}${host.diskFstype ? ` (${host.diskFstype})` : ""}`
        : "",
    },
    { label: "가상화", value: host.virtualization },
    {
      label: "프로세스",
      value: host.processCount === null ? "" : `${host.processCount}`,
    },
  ].filter((row) => row.value !== "");

  if (rows.length === 0) {
    return null;
  }

  return (
    <dl className="grid grid-cols-2 gap-x-4 gap-y-1 border-2 border-line bg-surface-subtle p-3 sm:grid-cols-3 lg:grid-cols-4">
      {rows.map((row) => (
        <div key={row.label} className="flex items-baseline gap-2 overflow-hidden">
          <dt className="shrink-0 font-mono text-[10px] font-black uppercase tracking-[0.1em] text-content-muted">
            {row.label}
          </dt>
          <dd className="truncate font-mono text-xs tabular-nums" title={row.value}>
            {row.value}
          </dd>
        </div>
      ))}
    </dl>
  );
}

function Stat({
  label,
  value,
  tone,
  caption,
}: {
  label: string;
  value: string | number;
  tone?: string;
  /** 막대의 caption과 같은 자리. 네 칸의 높이를 맞춰준다. */
  caption?: string;
}) {
  return (
    <div className="border-2 border-line bg-surface p-3">
      <dt className="font-mono text-[10px] font-black uppercase tracking-[0.15em] text-content-muted">
        {label}
      </dt>
      <dd className={`mt-1 font-mono text-lg font-black tabular-nums ${tone ?? ""}`}>
        {value}
      </dd>
      {caption ? (
        <p className="mt-1 truncate font-mono text-[10px] text-content-subtle">
          {caption}
        </p>
      ) : null}
    </div>
  );
}

/** 뒤에서부터 처음 만나는 non-null 값. 없으면 null. */
function latestOf(
  points: MetricPoint[],
  pick: (point: MetricPoint) => number | null,
): number | null {
  for (let index = points.length - 1; index >= 0; index -= 1) {
    const value = pick(points[index]);
    if (value !== null) {
      return value;
    }
  }
  return null;
}

/**
 * 컨테이너 생성 시각을 차트 마커로 바꾼다. 컨테이너가 다시 만들어진 시각이
 * 곧 배포된 시각이라 Jenkins·GitLab 연동 없이 배포 시점을 표시할 수 있다.
 *
 * <p>한계: 지금 떠 있는 컨테이너만 스냅샷에 있으므로 떴다가 사라진 배포는 보이지
 * 않는다. 조회 구간 밖의 생성 시각도 제외한다 — 40일 전에 뜬 컨테이너를 왼쪽 끝에
 * 붙여 그리면 "방금 배포했다"로 오독된다.
 */
function toDeployMarkers(
  containers: AgentContainer[],
  windowStart: number,
  windowEnd: number,
): ChartMarker[] {
  const span = windowEnd - windowStart;
  if (span <= 0) return [];

  return containers
    .flatMap((container) => {
      if (container.createdAt === null) return [];
      const createdMs = new Date(container.createdAt).getTime();
      if (Number.isNaN(createdMs)) return [];
      if (createdMs < windowStart || createdMs > windowEnd) return [];

      const time = new Date(createdMs).toLocaleTimeString("ko-KR", {
        hour: "2-digit",
        minute: "2-digit",
      });
      return [
        {
          ratio: (createdMs - windowStart) / span,
          label: `${time} ${container.name} 배포`,
        },
      ];
    })
    .sort((left, right) => left.ratio - right.ratio);
}

/**
 * "82 / 100GB" 형태의 맥락. 퍼센트만으로는 심각도를 알 수 없다 — 전체가 20GB인지
 * 500GB인지에 따라 남은 여유가 다르다. 총량을 모르면(구버전 에이전트) 생략한다.
 */
function usageCaption(percent: number | null, totalBytes: number | null) {
  if (percent === null || totalBytes === null) return undefined;
  return `${formatBytes((totalBytes * percent) / 100)} / ${formatBytes(totalBytes)}`;
}

/** 바이트를 사람이 읽는 단위로. 총 용량과 네트워크 속도에 함께 쓴다. */
function formatBytes(bytes: number) {
  if (bytes < 1024) return `${Math.round(bytes)}B`;
  const units = ["KB", "MB", "GB", "TB"];
  let value = bytes / 1024;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024;
    unitIndex += 1;
  }
  return `${value >= 100 ? Math.round(value) : value.toFixed(1)}${units[unitIndex]}`;
}

function formatWindow(minutes: number) {
  return minutes >= 60 ? `${minutes / 60}시간` : `${minutes}분`;
}

function formatUptime(seconds: number | null) {
  if (seconds === null) return "—";
  const days = Math.floor(seconds / 86_400);
  const hours = Math.floor((seconds % 86_400) / 3_600);
  if (days > 0) return `${days}d ${hours}h`;
  const minutes = Math.floor((seconds % 3_600) / 60);
  return `${hours}h ${minutes}m`;
}
