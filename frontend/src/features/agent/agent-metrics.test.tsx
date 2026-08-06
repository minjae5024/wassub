import { render } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { MetricLineChart } from "@/features/agent/components/MetricLineChart";
import { MetricMeter } from "@/features/agent/components/MetricMeter";
import { HealthUptimeBar } from "@/features/agent/components/HealthUptimeBar";
import type { MetricPoint } from "@/features/agent/api/agent-api";
import { ContainerList } from "@/features/agent/components/ContainerList";

function polylines(container: HTMLElement) {
  return Array.from(container.querySelectorAll("polyline"));
}

describe("MetricLineChart", () => {
  it("null 구간에서 선을 끊어 별도 polyline으로 그린다", () => {
    // 없는 값을 직선으로 이으면 관측하지 않은 구간을 관측한 것처럼 보여준다.
    const { container } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        max={100}
        accent="#000"
        values={[10, 20, null, 40, 50]}
        labels={["00:00", "00:01", "00:02", "00:03", "00:04"]}
      />,
    );

    expect(polylines(container)).toHaveLength(2);
  });

  it("데이터가 없으면 안내 문구를 보여주고 선을 그리지 않는다", () => {
    const { container, getByText } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        values={[null, null]}
        labels={[]}
        accent="#000"
      />,
    );

    expect(polylines(container)).toHaveLength(0);
    expect(getByText("데이터 없음")).toBeTruthy();
  });

  it("max를 넘는 값도 차트 영역 안에 머문다", () => {
    // 상한을 준 지표(CPU/메모리)에서 100을 넘는 값이 와도 그래프를 벗어나면 안 된다.
    const { container } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        max={100}
        accent="#000"
        values={[50, 150]}
        labels={["a", "b"]}
      />,
    );

    const points = polylines(container)[0].getAttribute("points") ?? "";
    const ys = points
      .split(" ")
      .map((pair) => Number(pair.split(",")[1]))
      .filter((y) => !Number.isNaN(y));

    // 상단 패딩(12) 이상이어야 = 위로 삐져나가지 않았다.
    expect(Math.min(...ys)).toBeGreaterThanOrEqual(12);
  });

  it("마지막 값이 null이면 직전 non-null 값을 현재값으로 표시한다", () => {
    const { getByText } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        max={100}
        accent="#000"
        values={[10, 42.5, null]}
        labels={["a", "b", "c"]}
      />,
    );

    expect(getByText("42.5%")).toBeTruthy();
  });
});

describe("ContainerList", () => {
  it("컨테이너가 없으면 Docker 미사용 안내를 보여준다", () => {
    const { getByText } = render(<ContainerList containers={[]} />);
    expect(getByText(/Docker를 사용하지 않는/)).toBeTruthy();
  });

  it("Docker가 준 status 문자열을 그대로 표시한다", () => {
    // "Exited (137) 5 minutes ago"에는 종료 코드와 경과 시간이 함께 담겨 있어
    // 가공하지 않고 그대로 보여주는 것이 정보량이 크다.
    const { getByText } = render(
      <ContainerList
        containers={[
          {
            name: "backend",
            state: "exited",
            status: "Exited (137) 5 minutes ago",
            image: "backend:latest",
            ports: "",
            createdAt: null,
          },
        ]}
      />,
    );

    expect(getByText("Exited (137) 5 minutes ago")).toBeTruthy();
    expect(getByText("exited")).toBeTruthy();
  });

  it("createdAt이 있으면 배포 시각을 보여준다", () => {
    // 컨테이너가 만들어진 시각 = 배포된 시각이다.
    // 이 스위트는 globals:false라 RTL 자동 cleanup이 걸리지 않는다 — 앞선 테스트의
    // DOM이 남아 있으므로 document 전역이 아니라 이 render의 container만 조회한다.
    const { container } = render(
      <ContainerList
        containers={[
          {
            name: "backend",
            state: "running",
            status: "Up 3 hours",
            image: "backend:latest",
            ports: "",
            createdAt: "2026-08-05T12:14:00Z",
          },
        ]}
      />,
    );

    expect(container.textContent).toMatch(/배포 /);
  });

  it("createdAt이 없으면 배포 줄을 그리지 않는다", () => {
    // 구버전 에이전트는 createdAt을 보내지 않는다. "배포 " 뒤에 빈 값을 남기면 안 된다.
    const { container } = render(
      <ContainerList
        containers={[
          {
            name: "backend",
            state: "running",
            status: "Up 3 hours",
            image: "backend:latest",
            ports: "",
            createdAt: null,
          },
        ]}
      />,
    );

    expect(container.textContent).not.toMatch(/배포 /);
  });
});

function point(overrides: Partial<MetricPoint>): MetricPoint {
  return {
    bucket: "2026-08-05T12:00:00Z",
    cpuPercent: null,
    memoryUsedPercent: null,
    diskUsedPercent: null,
    load1: null,
    load5: null,
    load15: null,
    networkRxBytesPerSec: null,
    networkTxBytesPerSec: null,
    healthStatusCode: null,
    healthLatencyMs: null,
    ...overrides,
  };
}

describe("HealthUptimeBar", () => {
  it("구간마다 막대를 하나씩 그린다", () => {
    const { container } = render(
      <HealthUptimeBar
        points={[
          point({ healthStatusCode: 200, healthLatencyMs: 12 }),
          point({ healthStatusCode: 200, healthLatencyMs: 15 }),
          point({ healthStatusCode: 500, healthLatencyMs: 30 }),
        ]}
        windowLabel="1시간"
      />,
    );

    expect(container.querySelectorAll("[title]")).toHaveLength(3);
  });

  it("검사하지 않은 구간은 uptime 분모에서 뺀다", () => {
    // 검사 안 한 구간을 실패로 세면 실제보다 낮게, 성공으로 세면 높게 나온다.
    // 관측된 2개 중 1개가 정상이므로 50.00%여야 한다.
    const { container } = render(
      <HealthUptimeBar
        points={[
          point({ healthStatusCode: 200, healthLatencyMs: 12 }),
          point({ healthStatusCode: 500, healthLatencyMs: 30 }),
          point({}),
          point({}),
        ]}
        windowLabel="1시간"
      />,
    );

    expect(container.textContent).toContain("50.00% 정상");
  });

  it("관측이 하나도 없으면 퍼센트 대신 안내를 보여준다", () => {
    const { container } = render(
      <HealthUptimeBar points={[point({}), point({})]} windowLabel="30분" />,
    );

    expect(container.textContent).toContain("관측 없음");
  });

  it("느린 응답은 정상과 다른 색으로 구분한다", () => {
    // 200이지만 1초를 넘으면 "살아는 있는데 문제 있음"이라 초록이 아니다.
    const { container } = render(
      <HealthUptimeBar
        points={[point({ healthStatusCode: 200, healthLatencyMs: 3_000 })]}
        windowLabel="30분"
      />,
    );

    const bar = container.querySelector<HTMLElement>("[title]");
    expect(bar?.getAttribute("title")).toContain("느림");
    expect(bar?.style.backgroundColor).not.toBe("");
  });

  it("포인트가 없으면 안내 문구를 보여준다", () => {
    const { container } = render(
      <HealthUptimeBar points={[]} windowLabel="30분" />,
    );

    expect(container.textContent).toContain("아직 수집된 구간이 없습니다");
  });
});

describe("MetricMeter", () => {
  it("퍼센트와 총량 맥락을 함께 보여준다", () => {
    const { container } = render(
      <MetricMeter label="Disk" percent={58.1} caption="58.1GB / 100GB" />,
    );

    expect(container.textContent).toContain("58.1%");
    expect(container.textContent).toContain("58.1GB / 100GB");
  });

  it("값이 없으면 막대를 0으로 두고 —를 보여준다", () => {
    const { container } = render(<MetricMeter label="CPU" percent={null} />);
    expect(container.textContent).toContain("—");
  });

  it("100을 넘는 값도 막대가 100%를 넘지 않는다", () => {
    const { container } = render(<MetricMeter label="CPU" percent={140} />);
    const bar = container.querySelector<HTMLElement>("[style*='width']");
    expect(bar?.style.width).toBe("100%");
  });
});

describe("MetricLineChart 보조 계열", () => {
  it("compare 계열을 점선으로 함께 그린다", () => {
    // Load 1m/15m처럼 비교가 목적인 쌍은 한 축에 겹쳐야 추세가 읽힌다.
    const { container } = render(
      <MetricLineChart
        label="Load"
        unit=""
        accent="#000"
        values={[1, 2, 3]}
        labels={["a", "b", "c"]}
        compare={{ label: "15m", values: [2, 2, 2] }}
      />,
    );

    const dashed = Array.from(container.querySelectorAll("polyline")).filter(
      (line) => line.getAttribute("stroke-dasharray") !== null,
    );
    expect(dashed).toHaveLength(1);
    expect(container.textContent).toContain("15m");
  });

  it("minCeiling이 축 바닥을 잡아 작은 값이 꼭대기에 닿지 않는다", () => {
    // 14ms가 축 꼭대기에 그려지면 정상인데도 심각해 보인다.
    const { container } = render(
      <MetricLineChart
        label="Health"
        unit="ms"
        accent="#000"
        values={[14]}
        labels={["a"]}
        minCeiling={100}
      />,
    );

    // 축 최상단 라벨이 100이어야 한다(14가 아니라).
    expect(container.textContent).toContain("100");
  });
});

describe("MetricLineChart 배포 마커", () => {
  it("마커를 세로 점선으로 그린다", () => {
    const { container } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        max={100}
        accent="#000"
        values={[10, 20, 30]}
        labels={["a", "b", "c"]}
        markers={[{ ratio: 0.5, label: "12:30 backend 배포" }]}
      />,
    );

    const dashed = Array.from(container.querySelectorAll("line")).filter(
      (line) => line.getAttribute("stroke-dasharray") !== null,
    );
    expect(dashed).toHaveLength(1);
  });

  it("마커가 없으면 점선을 그리지 않는다", () => {
    const { container } = render(
      <MetricLineChart
        label="CPU"
        unit="%"
        max={100}
        accent="#000"
        values={[10, 20]}
        labels={["a", "b"]}
      />,
    );

    const dashed = Array.from(container.querySelectorAll("line")).filter(
      (line) => line.getAttribute("stroke-dasharray") !== null,
    );
    expect(dashed).toHaveLength(0);
  });

  it("formatter로 값 표시를 바꾼다", () => {
    // 네트워크는 B/s 원값이라 그대로 두면 "1258291"처럼 읽을 수 없다.
    const { container } = render(
      <MetricLineChart
        label="Network In"
        unit="/s"
        accent="#000"
        values={[1_048_576]}
        labels={["a"]}
        formatter={(value) => `${Math.round(value / 1_048_576)}MB`}
      />,
    );

    expect(container.textContent).toContain("1MB/s");
  });
});
