"use client";

import type { MetricPoint } from "@/features/agent/api/agent-api";

/** 이 값을 넘으면 "응답은 하지만 느리다"로 본다. */
const SLOW_MS = 1_000;

/**
 * 검사하지 않은 구간의 색. uptime 분모에서 제외할 구간을 이 값으로 판별하므로
 * 문자열을 흩어놓지 않고 한 곳에 둔다.
 */
const NOT_OBSERVED = "var(--color-line-subtle)";

type Segment = {
  tone: string;
  title: string;
};

/**
 * Statuspage 스타일 헬스체크 이력 막대.
 *
 * <p>막대 하나가 버킷 하나다(30m·1h는 1분, 24h는 10분). 선 그래프 대신 쓰는 이유:
 * 헬스체크는 연속적인 수치가 아니라 <b>상태</b>라서, "언제 빨간 구간이 있었나"가
 * "몇 ms였나"보다 먼저 알고 싶은 정보다. 상태와 지연을 색 하나에 담으면 세로 20px로
 * 선 그래프 160px과 같은 질문에 답할 수 있다.
 *
 * <p><b>데이터가 없는 구간은 회색이다.</b> 초록으로 칠하면 "그 시간에 정상이었다"는
 * 거짓이 된다 — 에이전트가 꺼져 있던 구간과 정상이던 구간은 완전히 다른 사실이다.
 */
export function HealthUptimeBar({
  points,
  windowLabel,
}: {
  points: MetricPoint[];
  windowLabel: string;
}) {
  const segments: Segment[] = points.map((point) => {
    const time = new Date(point.bucket).toLocaleTimeString("ko-KR", {
      hour: "2-digit",
      minute: "2-digit",
    });
    const code = point.healthStatusCode;
    const latency = point.healthLatencyMs;

    // 헬스체크 URL 미설정이면 코드도 지연도 없다 — 장애가 아니라 "검사 안 함"이다.
    if (code === null && latency === null) {
      return { tone: NOT_OBSERVED, title: `${time} · 검사 안 함` };
    }
    if (code === null) {
      return {
        tone: "var(--color-danger)",
        title: `${time} · 응답 없음`,
      };
    }

    const suffix = latency === null ? "" : ` · ${latency}ms`;
    if (code >= 400 && code !== 401 && code !== 403) {
      return { tone: "var(--color-danger)", title: `${time} · ${code}${suffix}` };
    }
    if (latency !== null && latency >= SLOW_MS) {
      return {
        tone: "var(--color-highlight)",
        title: `${time} · ${code} 느림${suffix}`,
      };
    }
    return { tone: "var(--color-success)", title: `${time} · ${code}${suffix}` };
  });

  // 관측된 구간만 분모로 쓴다. 검사하지 않은 구간을 실패로 세면 uptime이 실제보다
  // 낮게 나오고, 성공으로 세면 높게 나온다 — 둘 다 틀리므로 제외한다.
  const observed = segments.filter((segment) => segment.tone !== NOT_OBSERVED);
  const healthy = observed.filter(
    (segment) => segment.tone === "var(--color-success)",
  );
  const uptime =
    observed.length === 0
      ? null
      : ((healthy.length / observed.length) * 100).toFixed(2);

  return (
    <div className="border-2 border-line bg-surface p-3">
      <div className="flex items-baseline justify-between gap-2">
        <span className="font-mono text-[10px] font-black uppercase tracking-[0.15em] text-content-muted">
          헬스체크 이력
        </span>
        <span className="font-mono text-xs font-black tabular-nums text-content-muted">
          {uptime === null ? "관측 없음" : `${uptime}% 정상`}
        </span>
      </div>

      {segments.length === 0 ? (
        <p className="mt-2 text-xs text-content-muted">아직 수집된 구간이 없습니다.</p>
      ) : (
        <div className="mt-2 flex h-6 gap-px" role="img" aria-label="헬스체크 이력">
          {segments.map((segment, index) => (
            <div
              key={index}
              className="min-w-0 flex-1 transition-colors duration-300"
              style={{ backgroundColor: segment.tone }}
              title={segment.title}
            />
          ))}
        </div>
      )}

      <div className="mt-1 flex justify-between font-mono text-[10px] text-content-subtle">
        <span>{windowLabel} 전</span>
        <span>지금</span>
      </div>
    </div>
  );
}
