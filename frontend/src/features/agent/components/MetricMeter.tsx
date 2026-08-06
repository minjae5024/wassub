"use client";

/**
 * 현재 값 하나를 막대로 보여주는 소형 지표.
 *
 * <p>차트를 쓰지 않는 이유: 디스크처럼 몇 시간 동안 소수점 한 자리도 안 움직이는
 * 값은 선 그래프로 그려도 직선 하나다. 160px 세로를 쓰면서 "지금 58%"라는 정보만
 * 주므로, 같은 정보를 한 줄에 담고 남은 공간을 실제로 움직이는 지표에 넘긴다.
 *
 * <p>임계값에 따라 색이 바뀐다 — 숫자를 읽지 않아도 위험한지 보인다.
 */
export function MetricMeter({
  label,
  percent,
  caption,
}: {
  label: string;
  percent: number | null;
  /** 총량처럼 퍼센트만으로 판단할 수 없는 맥락. 예: "82 / 100GB" */
  caption?: string;
}) {
  const value = percent ?? 0;
  const tone =
    percent === null
      ? "var(--color-content-subtle)"
      : value >= 90
        ? "var(--color-danger)"
        : value >= 75
          ? "var(--color-highlight)"
          : "var(--color-success)";

  return (
    <div className="border-2 border-line bg-surface p-3">
      <div className="flex items-baseline justify-between gap-2">
        <span className="font-mono text-[10px] font-black uppercase tracking-[0.15em] text-content-muted">
          {label}
        </span>
        <span
          className="font-mono text-lg font-black tabular-nums tracking-[-0.03em]"
          style={{ color: tone }}
        >
          {percent === null ? "—" : `${percent.toFixed(1)}%`}
        </span>
      </div>

      <div
        className="mt-2 h-2 w-full border border-line-subtle bg-surface-subtle"
        role="img"
        aria-label={`${label} ${percent === null ? "알 수 없음" : `${percent.toFixed(1)}퍼센트`}`}
      >
        <div
          className="h-full transition-[width] duration-500 ease-out"
          style={{
            width: `${Math.min(Math.max(value, 0), 100)}%`,
            backgroundColor: tone,
          }}
        />
      </div>

      {caption ? (
        <p className="mt-1 truncate font-mono text-[10px] text-content-subtle">{caption}</p>
      ) : null}
    </div>
  );
}
