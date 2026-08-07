"use client";

import type { AgentContainer } from "@/features/agent/api/agent-api";

/** Docker의 State 값에 대응하는 배지 색. 모르는 상태는 중립 색으로 둔다. */
function stateStyle(state: string) {
  if (state === "running") return "bg-success text-on-strong";
  if (state === "restarting") return "bg-highlight text-content";
  if (state === "exited" || state === "dead") return "bg-danger text-on-strong";
  return "border-2 border-line text-content-muted";
}

/** 배포 시각을 "8/5 21:14" 형태로. 날짜까지 보여야 어제 것과 구분된다. */
function formatDeployedAt(isoTimestamp: string) {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) return "";
  return date.toLocaleString("ko-KR", {
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function ContainerList({ containers }: { containers: AgentContainer[] }) {
  if (containers.length === 0) {
    return (
      <p className="border-2 border-dashed border-line p-4 text-sm text-content-muted">
        실행 중인 컨테이너가 없습니다. Docker를 사용하지 않는 서버일 수 있습니다.
      </p>
    );
  }

  return (
    <ul className="grid gap-2 sm:grid-cols-2">
      {containers.map((container) => (
        <li key={container.name} className="border-2 border-line bg-surface p-3">
          <div className="flex items-center justify-between gap-2">
            <span className="truncate font-mono text-sm font-black tracking-[-0.02em]">
              {container.name}
            </span>
            <span
              className={`shrink-0 px-2 py-0.5 font-mono text-[10px] font-black uppercase tracking-[0.1em] ${stateStyle(
                container.state,
              )}`}
            >
              {container.state}
            </span>
          </div>
          {/* Docker가 만들어주는 문자열을 그대로 보여준다. "Up 3 hours (healthy)",
              "Exited (137) 5 minutes ago"처럼 종료 코드와 경과 시간이 함께 담겨 정보량이 크다. */}
          <p className="mt-1 truncate text-xs text-content-muted">{container.status}</p>
          <p className="mt-0.5 truncate text-xs text-content-subtle">
            {container.image}
            {container.ports ? ` · ${container.ports}` : ""}
          </p>
          {/* 컨테이너가 만들어진 시각 = 배포된 시각. "지금 도는 게 언제 올라간
              것인가"는 팀에서 매일 묻는 질문이다. */}
          {container.createdAt ? (
            <p className="mt-0.5 truncate font-mono text-[10px] text-content-subtle">
              배포 {formatDeployedAt(container.createdAt)}
            </p>
          ) : null}
        </li>
      ))}
    </ul>
  );
}
