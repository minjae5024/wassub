"use client";

import { useId } from "react";

/**
 * 차트 위에 세로선으로 표시할 사건. 지금은 컨테이너 생성(=배포) 시각이다.
 *
 * <p>위치를 인덱스가 아니라 0~1 비율로 받는다 — 배포 시각은 버킷 경계에 맞아떨어지지
 * 않으므로 인덱스로는 표현할 수 없다.
 */
export type ChartMarker = {
  ratio: number;
  label: string;
};

type Props = {
  label: string;
  unit: string;
  values: (number | null)[];
  labels: string[];
  /** CSS 변수명(--color-accent 등)이 아니라 실제 색 문자열. 호출부에서 토큰을 넘긴다. */
  accent: string;
  /** null이면 데이터 최대값에 맞춘다. CPU/메모리처럼 상한이 정해진 지표는 100을 준다. */
  max?: number | null;
  /** 배포 마커. 스파이크와 배포 시각을 같은 축에서 읽게 한다. */
  markers?: ChartMarker[];
  /** 값 포맷을 바꾼다(네트워크의 B/s → KB/s 등). 기본은 숫자 축약. */
  formatter?: (value: number) => string;
  /**
   * 같은 축에 겹쳐 그릴 보조 계열. 비교가 목적인 쌍(Load 1m/15m)을 차트 두 개로
   * 나누면 눈이 두 번 왕복해야 해서 오히려 읽기 어렵다.
   */
  compare?: { label: string; values: (number | null)[] } | null;
  /**
   * y축 최소 상한. 값이 작을 때 축이 노이즈에 맞춰 확대되는 것을 막는다 —
   * 14ms 응답시간이 축 꼭대기에 닿으면 심각해 보이지만 실제로는 정상이다.
   */
  minCeiling?: number;
};

const WIDTH = 600;
const HEIGHT = 160;
const PADDING = { top: 12, right: 8, bottom: 18, left: 36 };

/**
 * 의존성 없는 SVG 라인 차트.
 *
 * 차트 라이브러리를 쓰지 않는 이유: 표시할 포인트가 30~60개인 라인 차트라
 * polyline 한 줄로 충분하다. 애니메이션도 CSS transition이 더 직접적이다.
 *
 * viewBox 좌표계로만 그리고 크기는 CSS에 맡기므로 컨테이너 폭에 반응한다.
 */
export function MetricLineChart({
  label,
  unit,
  values,
  labels,
  accent,
  max = null,
  markers = [],
  formatter = formatValue,
  compare = null,
  minCeiling = 0,
}: Props) {
  const gradientId = useId();
  const plotWidth = WIDTH - PADDING.left - PADDING.right;
  const plotHeight = HEIGHT - PADDING.top - PADDING.bottom;

  const present = values.filter((value): value is number => value !== null);
  const comparePresent = (compare?.values ?? []).filter(
    (value): value is number => value !== null,
  );
  const hasData = present.length > 0;

  // 상한이 없는 지표(load, 네트워크)는 데이터에 맞춘다. 보조 계열이 있으면 두 계열이
  // 같은 축을 써야 비교가 성립하므로 함께 넣는다. 전부 0이면 1로 두어 0으로 나누는
  // 것을 피한다.
  const ceiling =
    max ??
    Math.max(...(present.length || comparePresent.length
      ? [...present, ...comparePresent]
      : [1]), minCeiling, 1);

  const x = (index: number) =>
    values.length <= 1
      ? PADDING.left + plotWidth / 2
      : PADDING.left + (index / (values.length - 1)) * plotWidth;

  const y = (value: number) =>
    PADDING.top + plotHeight - (Math.min(value, ceiling) / ceiling) * plotHeight;

  // null 구간은 선을 끊는다 — 없는 값을 직선으로 이으면 관측하지 않은 구간을
  // 관측한 것처럼 보여준다.
  const toSegments = (series: (number | null)[]) => {
    const result: string[] = [];
    let current: string[] = [];
    series.forEach((value, index) => {
      if (value === null) {
        if (current.length > 1) result.push(current.join(" "));
        current = [];
        return;
      }
      current.push(`${x(index).toFixed(1)},${y(value).toFixed(1)}`);
    });
    if (current.length > 1) result.push(current.join(" "));
    return result;
  };

  const segments = toSegments(values);
  const compareSegments = compare ? toSegments(compare.values) : [];

  // 마지막 non-null 인덱스. 뒤에서부터 찾는다 — 최근 샘플에서 이 지표만 수집이
  // 실패했을 때도 직전 값을 표시한다.
  let lastIndex = -1;
  for (let index = values.length - 1; index >= 0; index -= 1) {
    if (values[index] !== null) {
      lastIndex = index;
      break;
    }
  }
  const latest: number | null = lastIndex >= 0 ? values[lastIndex] : null;

  const areaPoints =
    segments.length > 0
      ? `${PADDING.left},${PADDING.top + plotHeight} ${segments.join(" ")} ${
          PADDING.left + plotWidth
        },${PADDING.top + plotHeight}`
      : "";

  return (
    <figure className="border-2 border-line bg-surface p-4">
      <figcaption className="mb-2 flex items-baseline justify-between gap-2">
        <span className="font-mono text-xs font-black uppercase tracking-[0.15em] text-content-muted">
          {label}
          {compare ? (
            <span className="ml-2 font-normal normal-case tracking-normal opacity-70">
              ┄ {compare.label}
            </span>
          ) : null}
        </span>
        <span
          className="font-mono text-xl font-black tabular-nums tracking-[-0.03em]"
          style={{ color: accent }}
        >
          {latest === null ? "—" : `${formatter(latest)}${unit}`}
        </span>
      </figcaption>

      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        className="h-40 w-full text-content-muted"
        role="img"
        aria-label={`${label} 추이`}
        preserveAspectRatio="none"
      >
        <defs>
          <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor={accent} stopOpacity="0.3" />
            <stop offset="100%" stopColor={accent} stopOpacity="0" />
          </linearGradient>
        </defs>

        {[0, 0.5, 1].map((ratio) => {
          const lineY = PADDING.top + plotHeight * ratio;
          return (
            <g key={ratio}>
              <line
                x1={PADDING.left}
                x2={PADDING.left + plotWidth}
                y1={lineY}
                y2={lineY}
                stroke="currentColor"
                strokeOpacity="0.2"
                strokeWidth="1"
              />
              <text
                x={PADDING.left - 6}
                y={lineY + 3}
                textAnchor="end"
                className="fill-current text-[9px] opacity-60"
              >
                {formatter(ceiling * (1 - ratio))}
              </text>
            </g>
          );
        })}

        {/* 배포 마커는 데이터 선보다 먼저 그려 뒤에 깔리게 한다. */}
        {markers.map((marker, index) => {
          const markerX = PADDING.left + marker.ratio * plotWidth;
          return (
            <g key={`${marker.label}-${index}`}>
              <line
                x1={markerX}
                x2={markerX}
                y1={PADDING.top}
                y2={PADDING.top + plotHeight}
                stroke="currentColor"
                strokeOpacity="0.5"
                strokeWidth="1"
                strokeDasharray="3 3"
              />
              <title>{marker.label}</title>
            </g>
          );
        })}

        {/* 보조 계열은 점선 + 낮은 불투명도로 뒤에 둔다 — 주 계열이 주인공이고
            이쪽은 비교 기준선이다. */}
        {compareSegments.map((points, index) => (
          <polyline
            key={`compare-${index}`}
            points={points}
            fill="none"
            stroke={accent}
            strokeOpacity="0.45"
            strokeWidth="1.5"
            strokeDasharray="4 3"
            strokeLinejoin="round"
            strokeLinecap="round"
            style={{ transition: "all 600ms ease-out" }}
          />
        ))}

        {hasData ? (
          <>
            {areaPoints ? (
              <polygon
                points={areaPoints}
                fill={`url(#${gradientId})`}
                style={{ transition: "all 600ms ease-out" }}
              />
            ) : null}
            {segments.map((points, index) => (
              <polyline
                key={index}
                points={points}
                fill="none"
                stroke={accent}
                strokeWidth="2"
                strokeLinejoin="round"
                strokeLinecap="round"
                style={{ transition: "all 600ms ease-out" }}
              />
            ))}
            {lastIndex >= 0 && latest !== null ? (
              <circle
                cx={x(lastIndex)}
                cy={y(latest)}
                r="3.5"
                fill={accent}
                style={{ transition: "all 600ms ease-out" }}
              />
            ) : null}
          </>
        ) : (
          <text
            x={WIDTH / 2}
            y={HEIGHT / 2}
            textAnchor="middle"
            className="fill-current text-[11px] opacity-60"
          >
            데이터 없음
          </text>
        )}

        {labels.length > 0 ? (
          <>
            <text
              x={PADDING.left}
              y={HEIGHT - 4}
              className="fill-current text-[9px] opacity-60"
            >
              {labels[0]}
            </text>
            <text
              x={PADDING.left + plotWidth}
              y={HEIGHT - 4}
              textAnchor="end"
              className="fill-current text-[9px] opacity-60"
            >
              {labels[labels.length - 1]}
            </text>
          </>
        ) : null}
      </svg>
    </figure>
  );
}

function formatValue(value: number) {
  if (value >= 1000) return Math.round(value).toLocaleString();
  if (value >= 100) return value.toFixed(0);
  if (value >= 10) return value.toFixed(1);
  return value.toFixed(2).replace(/\.?0+$/, "");
}
