import {
  deleteJson,
  getJson,
  postJson,
  type ApiSuccessResponse,
} from "@/lib/api/http-client";

// Why: 서버가 enum으로 주는 값(status, result, triggerType, mode, outcome, 분석 status)을 좁은 union으로
// 받지 않고 string 으로 둔다. 백엔드 enum 은 이미 OTHER 를 갖고 있고 AiReviewJobStatus 에는
// SUPERSEDED·CANCELLED 가 예정되어 있다. union 으로 좁히면 새 값 하나에 파싱이 실패해 응답 전체가
// "서버 응답 형식이 올바르지 않습니다"가 된다. 표시 매핑은 model 계층이 fallback 과 함께 처리한다.

export type JenkinsConnection = {
  connected: boolean;
  connectionStatus: string | null;
  jenkinsUrl: string | null;
  jenkinsCredentialId: string | null;
};

export type JenkinsConnectInput = {
  jenkinsUrl: string;
  username: string;
  apiKey: string;
};

/** 1단 드롭다운 항목. `status`는 SUCCESS / FAILURE / NONE 세 가지로 좁혀져 온다. */
export type JenkinsJobStatus = {
  name: string;
  status: string;
};

/** 2단 호버 항목. 서버가 5건으로 고정해 준다. */
export type JenkinsBuildSummary = {
  buildNumber: number;
  /** SUCCESS / FAILURE / UNSTABLE / ABORTED / NOT_BUILT. 진행 중이면 null */
  result: string | null;
  building: boolean;
  timestamp: string;
  /** 커밋 작성자다. 빌드 유발자가 아니며 null 이 정상값이다. */
  commitAuthor: string | null;
};

export type JenkinsBuildHistory = {
  jobName: string;
  builds: JenkinsBuildSummary[];
};

export type JenkinsJobParameter = {
  name: string;
  /** STRING / BOOLEAN / CHOICE / PASSWORD / OTHER */
  type: string;
  description: string | null;
  defaultValue: string | null;
  /** CHOICE 일 때만 채워진다. */
  choices: string[] | null;
};

export type JenkinsJobParameters = {
  jobName: string;
  parameters: JenkinsJobParameter[];
};

/**
 * AI 로그 분석의 상태와 결과.
 *
 * 빌드 상세의 `aiAnalysis` 필드이면서 분석 요청의 응답이기도 하다. 이 필드 자체가 null 이면
 * 아직 아무도 분석을 요청하지 않은 빌드다.
 */
export type JenkinsBuildAnalysis = {
  jobId: string;
  /** PENDING_DELIVERY / SUBMITTED / RESULT_RECEIVED / COMPLETED / SKIPPED / FAILED */
  status: string;
  /** 화면에 그대로 렌더하는 분석 본문. 결과 전에는 null */
  markdown: string | null;
  /**
   * AI 가 준 구조화 필드. 키는 snake_case 이고 가공하지 않는다.
   *
   * Why: 백엔드도 jsonb 를 되읽은 값이라 모양을 보장하지 않고 기대와 다르면 비운다. 여기서 4개
   * 키를 강제하면 AI 가 계약을 벗어날 때 빌드 상세 조회 전체가 실패한다.
   */
  data: Record<string, unknown> | null;
  skipReason: string | null;
  errorCode: string | null;
  requestedAt: string;
};

export type JenkinsBuildDetail = {
  jobName: string;
  buildNumber: number;
  result: string | null;
  building: boolean;
  timestamp: string;
  /** 진행 중이면 null 이다. 0 으로 오지 않는다. */
  durationMs: number | null;
  /** USER / WEBHOOK / SYSTEM / OTHER */
  triggerType: string;
  sourceBranch: string | null;
  targetBranch: string | null;
  commitHash: string | null;
  commitMessage: string | null;
  commitAuthor: string | null;
  logUrl: string;
  aiAnalysis: JenkinsBuildAnalysis | null;
};

export type JenkinsLogSnippet = {
  jobName: string;
  buildNumber: number;
  logSnippet: string;
  lineCount: number;
  /** FULL / ANCHORED / TAIL / EMPTY */
  mode: string;
  truncated: boolean;
};

/** 설정 탭의 전체 job 목록 항목. */
export type JenkinsManagedJob = {
  name: string;
  itemType: string;
  /** Jenkins 실제 설정에 우리 엔드포인트가 있는지 */
  injected: boolean;
  /** 우리 DB 에 주입 기록이 있는지 */
  recorded: boolean;
  /** 재인덱싱 시 주입이 사라질 수 있는 브랜치 job 인지 */
  recomputed: boolean;
};

/** JobProperty 를 붙일 수 없어 주입 대상이 아닌 아이템(폴더·멀티브랜치). */
export type JenkinsJobContainer = {
  name: string;
  itemType: string;
};

export type JenkinsJobList = {
  jobs: JenkinsManagedJob[];
  containers: JenkinsJobContainer[];
};

export type JenkinsJobActionResult = {
  name: string;
  itemType: string | null;
  /**
   * INJECTED / REINJECTED / ALREADY_INJECTED / RECORD_RESTORED / REMOVED / NOT_INJECTED /
   * FAILED / NOT_FOUND
   */
  outcome: string;
  error: string | null;
};

export type JenkinsJobActionSummary = {
  results: JenkinsJobActionResult[];
};

/** 웹훅 주입·제거 대상. `all` 과 `jobNames` 중 정확히 하나만 보내야 한다(둘 다 주면 400). */
export type JenkinsWebhookTarget =
  | { all: true }
  | { jobNames: string[] };

function asRecord(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new TypeError("Expected object");
  }
  return value as Record<string, unknown>;
}

function asString(value: unknown): string {
  if (typeof value !== "string") throw new TypeError("Expected string");
  return value;
}

function asNumber(value: unknown): number {
  if (typeof value !== "number") throw new TypeError("Expected number");
  return value;
}

function asBoolean(value: unknown): boolean {
  if (typeof value !== "boolean") throw new TypeError("Expected boolean");
  return value;
}

function asArray(value: unknown): unknown[] {
  if (!Array.isArray(value)) throw new TypeError("Expected array");
  return value;
}

function asNullableString(value: unknown): string | null {
  if (value === null || value === undefined) return null;
  return asString(value);
}

function asNullableNumber(value: unknown): number | null {
  if (value === null || value === undefined) return null;
  return asNumber(value);
}

function asNullableRecord(value: unknown): Record<string, unknown> | null {
  if (value === null || value === undefined) return null;
  return asRecord(value);
}

function parseConnection(value: unknown): JenkinsConnection {
  const connection = asRecord(value);
  return {
    connected: asBoolean(connection.connected),
    connectionStatus: asNullableString(connection.connectionStatus),
    jenkinsUrl: asNullableString(connection.jenkinsUrl),
    jenkinsCredentialId: asNullableString(connection.jenkinsCredentialId),
  };
}

function parseJobStatus(value: unknown): JenkinsJobStatus {
  const job = asRecord(value);
  return {
    name: asString(job.name),
    status: asString(job.status),
  };
}

function parseJobStatuses(value: unknown): JenkinsJobStatus[] {
  return asArray(asRecord(value).jobs).map(parseJobStatus);
}

function parseBuildSummary(value: unknown): JenkinsBuildSummary {
  const build = asRecord(value);
  return {
    buildNumber: asNumber(build.buildNumber),
    result: asNullableString(build.result),
    building: asBoolean(build.building),
    timestamp: asString(build.timestamp),
    commitAuthor: asNullableString(build.commitAuthor),
  };
}

function parseBuildHistory(value: unknown): JenkinsBuildHistory {
  const history = asRecord(value);
  return {
    jobName: asString(history.jobName),
    builds: asArray(history.builds).map(parseBuildSummary),
  };
}

function parseJobParameter(value: unknown): JenkinsJobParameter {
  const parameter = asRecord(value);
  return {
    name: asString(parameter.name),
    type: asString(parameter.type),
    description: asNullableString(parameter.description),
    defaultValue: asNullableString(parameter.defaultValue),
    choices:
      parameter.choices === null || parameter.choices === undefined
        ? null
        : asArray(parameter.choices).map(asString),
  };
}

function parseJobParameters(value: unknown): JenkinsJobParameters {
  const parameters = asRecord(value);
  return {
    jobName: asString(parameters.jobName),
    parameters: asArray(parameters.parameters).map(parseJobParameter),
  };
}

function parseBuildAnalysis(value: unknown): JenkinsBuildAnalysis {
  const analysis = asRecord(value);
  return {
    jobId: asString(analysis.jobId),
    status: asString(analysis.status),
    markdown: asNullableString(analysis.markdown),
    data: asNullableRecord(analysis.data),
    skipReason: asNullableString(analysis.skipReason),
    errorCode: asNullableString(analysis.errorCode),
    requestedAt: asString(analysis.requestedAt),
  };
}

function parseNullableBuildAnalysis(value: unknown): JenkinsBuildAnalysis | null {
  if (value === null || value === undefined) return null;
  return parseBuildAnalysis(value);
}

function parseBuildDetail(value: unknown): JenkinsBuildDetail {
  const build = asRecord(value);
  return {
    jobName: asString(build.jobName),
    buildNumber: asNumber(build.buildNumber),
    result: asNullableString(build.result),
    building: asBoolean(build.building),
    timestamp: asString(build.timestamp),
    durationMs: asNullableNumber(build.durationMs),
    triggerType: asString(build.triggerType),
    sourceBranch: asNullableString(build.sourceBranch),
    targetBranch: asNullableString(build.targetBranch),
    commitHash: asNullableString(build.commitHash),
    commitMessage: asNullableString(build.commitMessage),
    commitAuthor: asNullableString(build.commitAuthor),
    logUrl: asString(build.logUrl),
    aiAnalysis: parseNullableBuildAnalysis(build.aiAnalysis),
  };
}

function parseLogSnippet(value: unknown): JenkinsLogSnippet {
  const snippet = asRecord(value);
  return {
    jobName: asString(snippet.jobName),
    buildNumber: asNumber(snippet.buildNumber),
    logSnippet: asString(snippet.logSnippet),
    lineCount: asNumber(snippet.lineCount),
    mode: asString(snippet.mode),
    truncated: asBoolean(snippet.truncated),
  };
}

function parseManagedJob(value: unknown): JenkinsManagedJob {
  const job = asRecord(value);
  return {
    name: asString(job.name),
    itemType: asString(job.itemType),
    injected: asBoolean(job.injected),
    recorded: asBoolean(job.recorded),
    recomputed: asBoolean(job.recomputed),
  };
}

function parseJobContainer(value: unknown): JenkinsJobContainer {
  const container = asRecord(value);
  return {
    name: asString(container.name),
    itemType: asString(container.itemType),
  };
}

function parseJobList(value: unknown): JenkinsJobList {
  const list = asRecord(value);
  return {
    jobs: asArray(list.jobs).map(parseManagedJob),
    containers: asArray(list.containers).map(parseJobContainer),
  };
}

function parseJobActionResult(value: unknown): JenkinsJobActionResult {
  const result = asRecord(value);
  return {
    name: asString(result.name),
    itemType: asNullableString(result.itemType),
    outcome: asString(result.outcome),
    error: asNullableString(result.error),
  };
}

function parseJobActionSummary(value: unknown): JenkinsJobActionSummary {
  return {
    results: asArray(asRecord(value).results).map(parseJobActionResult),
  };
}

// Why: 수동 빌드는 202 로 응답하며 `data` 키 자체가 없다(실측). 연동 해제도 본문을 주지 않는다.
// 화면이 응답 본문을 쓰지 않으므로 검증하지 않는다 — 검증하면 나중에 백엔드가 필드를 추가할 때
// 실패할 뿐이고 얻는 것이 없다.
function parseNothing(): null {
  return null;
}

function basePath(workspaceId: number) {
  return `/api/workspaces/${workspaceId}/jenkins`;
}

/**
 * job fullName 을 쿼리스트링에 넣는다.
 *
 * Why: 멀티브랜치 job 이름은 `mb-probe/feature%2Ffoo` 처럼 이미 퍼센트 시퀀스를 포함한다.
 * `encodeURIComponent` 가 `%` 를 `%25` 로 한 번 더 감싸 서버가 원본 이름을 복원한다(실측).
 * 서버가 준 이름을 **그대로** 넘겨야 하며 표시용으로 디코딩한 값을 넘기면 404 가 된다.
 */
function jobNameQuery(jobName: string) {
  return `jobName=${encodeURIComponent(jobName)}`;
}

function unwrap<T>(response: ApiSuccessResponse<T>) {
  return response.data;
}

export async function getJenkinsConnection(
  workspaceId: number,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(`${basePath(workspaceId)}/connection`, parseConnection, {
      signal,
    }),
  );
}

export async function connectJenkins(
  workspaceId: number,
  input: JenkinsConnectInput,
) {
  return unwrap(
    await postJson(`${basePath(workspaceId)}/connect`, input, parseConnection),
  );
}

export async function disconnectJenkins(workspaceId: number) {
  return unwrap(
    await deleteJson(`${basePath(workspaceId)}/connect`, parseNothing),
  );
}

/**
 * 1단 드롭다운 목록.
 *
 * Jenkins 를 호출하지 않고 우리 DB 만 읽으므로 Jenkins 가 죽어 있어도 응답한다. 연동이 없으면
 * 404 가 아니라 빈 목록이다 — 헤더는 모든 페이지에서 열리므로 매번 404 를 내지 않는다.
 */
export async function getJenkinsJobStatuses(
  workspaceId: number,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(`${basePath(workspaceId)}/jobs/statuses`, parseJobStatuses, {
      signal,
    }),
  );
}

export async function getJenkinsJobBuilds(
  workspaceId: number,
  jobName: string,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(
      `${basePath(workspaceId)}/jobs/builds?${jobNameQuery(jobName)}`,
      parseBuildHistory,
      { signal },
    ),
  );
}

export async function getJenkinsBuildDetail(
  workspaceId: number,
  jobName: string,
  buildNumber: number,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(
      `${basePath(workspaceId)}/jobs/builds/${buildNumber}?${jobNameQuery(jobName)}`,
      parseBuildDetail,
      { signal },
    ),
  );
}

export async function getJenkinsJobParameters(
  workspaceId: number,
  jobName: string,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(
      `${basePath(workspaceId)}/jobs/parameters?${jobNameQuery(jobName)}`,
      parseJobParameters,
      { signal },
    ),
  );
}

/**
 * 수동 빌드 요청.
 *
 * 정의에 있는데 보내지 않은 파라미터는 Jenkins 가 기본값으로 채운다. PASSWORD 파라미터가 있는
 * job 은 서버가 400 으로 거절한다.
 */
export async function buildJenkinsJob(
  workspaceId: number,
  jobName: string,
  parameters?: Record<string, string>,
) {
  return unwrap(
    await postJson(
      `${basePath(workspaceId)}/jobs/build`,
      { jobName, parameters },
      parseNothing,
    ),
  );
}

/** 동의 화면에 보여줄 미리보기. 이 호출은 AI 에 아무것도 전송하지 않는다(실측). */
export async function getJenkinsLogSnippet(
  workspaceId: number,
  jobName: string,
  buildNumber: number,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(
      `${basePath(workspaceId)}/jobs/builds/${buildNumber}/log-snippet?${jobNameQuery(jobName)}`,
      parseLogSnippet,
      { signal },
    ),
  );
}

/**
 * 사용자 동의 후 로그를 AI 에 전송한다.
 *
 * 연타는 서버가 막는다 — 같은 빌드에 진행 중이거나 완료된 작업이 있으면 새로 만들지 않고 기존
 * 것을 돌려준다. FAILED·SKIPPED 면 새로 만든다.
 */
export async function requestJenkinsAnalysis(
  workspaceId: number,
  jobName: string,
  buildNumber: number,
) {
  return unwrap(
    await postJson(
      `${basePath(workspaceId)}/jobs/builds/${buildNumber}/analysis?${jobNameQuery(jobName)}`,
      {},
      parseBuildAnalysis,
    ),
  );
}

/**
 * 설정 탭의 전체 job 목록.
 *
 * Jenkins Script Console 을 호출해 무겁다. 설정 화면을 열 때만 부르고 자동 폴링하지 않는다.
 */
export async function getJenkinsJobs(
  workspaceId: number,
  signal?: AbortSignal,
) {
  return unwrap(
    await getJson(`${basePath(workspaceId)}/jobs`, parseJobList, { signal }),
  );
}

export async function injectJenkinsWebhooks(
  workspaceId: number,
  target: JenkinsWebhookTarget,
) {
  return unwrap(
    await postJson(
      `${basePath(workspaceId)}/jobs/inject`,
      target,
      parseJobActionSummary,
    ),
  );
}

export async function removeJenkinsWebhooks(
  workspaceId: number,
  target: JenkinsWebhookTarget,
) {
  return unwrap(
    await postJson(
      `${basePath(workspaceId)}/jobs/remove`,
      target,
      parseJobActionSummary,
    ),
  );
}
