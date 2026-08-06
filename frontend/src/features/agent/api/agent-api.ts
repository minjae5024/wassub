import { getJson, postWithoutBody } from "@/lib/api/http-client";

export type AgentStatus = "PENDING" | "HEALTHY" | "DISCONNECTED";

export type AgentInstall = {
  installCommand: string;
  uninstallCommand: string;
  token: string;
  status: AgentStatus;
  lastSeenAt: string | null;
};

export type MetricPoint = {
  bucket: string;
  cpuPercent: number | null;
  memoryUsedPercent: number | null;
  diskUsedPercent: number | null;
  load1: number | null;
  load5: number | null;
  load15: number | null;
  networkRxBytesPerSec: number | null;
  networkTxBytesPerSec: number | null;
  healthStatusCode: number | null;
  healthLatencyMs: number | null;
};

export type AgentContainer = {
  name: string;
  state: string;
  status: string;
  image: string;
  ports: string;
  /** 컨테이너 생성 시각 = 배포 시각. 차트의 배포 마커 근거다. */
  createdAt: string | null;
};

/** 호스트 사양·신원. 구버전 에이전트(0.2.x)는 보내지 않으므로 null일 수 있다. */
export type AgentHost = {
  hostname: string;
  os: string;
  platform: string;
  platformVersion: string;
  kernelVersion: string;
  kernelArch: string;
  virtualization: string;
  processCount: number | null;
  cpuModel: string;
  memoryTotalBytes: number | null;
  diskTotalBytes: number | null;
  diskFstype: string;
};

export type AgentMetrics = {
  range: string;
  status: AgentStatus;
  lastSeenAt: string | null;
  logicalCpuCount: number | null;
  uptimeSeconds: number | null;
  host: AgentHost | null;
  points: MetricPoint[];
  containers: AgentContainer[];
};

export const METRIC_RANGES = ["30m", "1h", "24h"] as const;
export type MetricRange = (typeof METRIC_RANGES)[number];

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function nullableNumber(value: unknown): number | null {
  return typeof value === "number" ? value : null;
}

function text(value: unknown): string {
  return typeof value === "string" ? value : "";
}

function parseStatus(value: unknown): AgentStatus {
  return value === "HEALTHY" || value === "DISCONNECTED" ? value : "PENDING";
}

function parseAgentInstall(value: unknown): AgentInstall {
  if (
    !isRecord(value) ||
    typeof value.installCommand !== "string" ||
    typeof value.uninstallCommand !== "string"
  ) {
    throw new TypeError("Invalid agent install response");
  }

  return {
    installCommand: value.installCommand,
    uninstallCommand: value.uninstallCommand,
    token: text(value.token),
    status: parseStatus(value.status),
    lastSeenAt: typeof value.lastSeenAt === "string" ? value.lastSeenAt : null,
  };
}

function parsePoint(value: unknown): MetricPoint {
  if (!isRecord(value) || typeof value.bucket !== "string") {
    throw new TypeError("Invalid metric point");
  }

  return {
    bucket: value.bucket,
    cpuPercent: nullableNumber(value.cpuPercent),
    memoryUsedPercent: nullableNumber(value.memoryUsedPercent),
    diskUsedPercent: nullableNumber(value.diskUsedPercent),
    load1: nullableNumber(value.load1),
    load5: nullableNumber(value.load5),
    load15: nullableNumber(value.load15),
    networkRxBytesPerSec: nullableNumber(value.networkRxBytesPerSec),
    networkTxBytesPerSec: nullableNumber(value.networkTxBytesPerSec),
    healthStatusCode: nullableNumber(value.healthStatusCode),
    healthLatencyMs: nullableNumber(value.healthLatencyMs),
  };
}

function parseContainer(value: unknown): AgentContainer {
  if (!isRecord(value)) {
    throw new TypeError("Invalid container entry");
  }

  return {
    name: text(value.name),
    state: text(value.state),
    status: text(value.status),
    image: text(value.image),
    ports: text(value.ports),
    createdAt: typeof value.createdAt === "string" ? value.createdAt : null,
  };
}

function parseHost(value: unknown): AgentHost | null {
  if (!isRecord(value)) {
    return null;
  }

  return {
    hostname: text(value.hostname),
    os: text(value.os),
    platform: text(value.platform),
    platformVersion: text(value.platformVersion),
    kernelVersion: text(value.kernelVersion),
    kernelArch: text(value.kernelArch),
    virtualization: text(value.virtualization),
    processCount: nullableNumber(value.processCount),
    cpuModel: text(value.cpuModel),
    memoryTotalBytes: nullableNumber(value.memoryTotalBytes),
    diskTotalBytes: nullableNumber(value.diskTotalBytes),
    diskFstype: text(value.diskFstype),
  };
}

function parseAgentMetrics(value: unknown): AgentMetrics {
  if (!isRecord(value) || !Array.isArray(value.points)) {
    throw new TypeError("Invalid agent metrics response");
  }

  return {
    range: text(value.range),
    status: parseStatus(value.status),
    lastSeenAt: typeof value.lastSeenAt === "string" ? value.lastSeenAt : null,
    logicalCpuCount: nullableNumber(value.logicalCpuCount),
    uptimeSeconds: nullableNumber(value.uptimeSeconds),
    host: parseHost(value.host),
    points: value.points.map(parsePoint),
    containers: Array.isArray(value.containers)
      ? value.containers.map(parseContainer)
      : [],
  };
}

export async function getAgentInstall(
  workspaceId: number,
  signal?: AbortSignal,
) {
  const response = await getJson(
    `/api/workspaces/${workspaceId}/agent/install`,
    parseAgentInstall,
    { signal },
  );
  return response.data;
}

export async function getAgentMetrics(
  workspaceId: number,
  range: MetricRange,
  signal?: AbortSignal,
) {
  const response = await getJson(
    `/api/workspaces/${workspaceId}/agent/metrics?range=${range}`,
    parseAgentMetrics,
    { signal },
  );
  return response.data;
}

export async function regenerateAgentToken(workspaceId: number) {
  const response = await postWithoutBody(
    `/api/workspaces/${workspaceId}/agent/token/regenerate`,
    parseAgentInstall,
  );
  return response.data;
}
