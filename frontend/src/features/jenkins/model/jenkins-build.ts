import type {
  JenkinsBuildAnalysis,
  JenkinsJobParameter,
} from "@/features/jenkins/api/jenkins-api";

/** 1단 드롭다운과 2단 호버의 상태 색. */
export type JenkinsBadgeTone = "success" | "danger" | "neutral";

const BADGE_TONES: Record<string, JenkinsBadgeTone> = {
  SUCCESS: "success",
  FAILURE: "danger",
  NONE: "neutral",
};

/**
 * job 배지 색. 서버가 SUCCESS / FAILURE / NONE 세 가지로 좁혀 준다.
 *
 * Why fallback: enum 에 값이 추가되어도 드롭다운이 깨지지 않아야 한다. 모르는 값은 회색이다.
 */
export function jobBadgeTone(status: string): JenkinsBadgeTone {
  return BADGE_TONES[status] ?? "neutral";
}

const BUILD_RESULT_TONES: Record<string, JenkinsBadgeTone> = {
  SUCCESS: "success",
  FAILURE: "danger",
  UNSTABLE: "danger",
  ABORTED: "danger",
  NOT_BUILT: "neutral",
};

/** 개별 빌드의 상태 색. `result`가 null 이고 `building`이면 진행 중(회색)이다. */
export function buildResultTone(
  result: string | null,
  building: boolean,
): JenkinsBadgeTone {
  if (building || result === null) return "neutral";
  return BUILD_RESULT_TONES[result] ?? "neutral";
}

const BUILD_RESULT_LABELS: Record<string, string> = {
  SUCCESS: "성공",
  FAILURE: "실패",
  UNSTABLE: "불안정",
  ABORTED: "중단",
  NOT_BUILT: "미실행",
};

export function buildResultLabel(result: string | null, building: boolean) {
  if (building) return "진행 중";
  if (result === null) return "정보 없음";
  return BUILD_RESULT_LABELS[result] ?? result;
}

const AI_ANALYSABLE_RESULTS = ["FAILURE", "UNSTABLE"];

/**
 * AI 분석을 요청할 수 있는 빌드인지.
 *
 * Why: 서버가 FAILURE·UNSTABLE 만 허용하고 나머지는 400 이다. 드롭다운의 빨간색과 범위가 다르다 —
 * ABORTED 는 빨갛게 보이지만 분석 대상이 아니다. 버튼을 이 기준으로 숨겨 400 을 만들지 않는다.
 */
export function isBuildAnalysable(result: string | null, building: boolean) {
  if (building || result === null) return false;
  return AI_ANALYSABLE_RESULTS.includes(result);
}

const TRIGGER_LABELS: Record<string, string> = {
  USER: "사용자",
  WEBHOOK: "웹훅",
  SYSTEM: "시스템",
  OTHER: "기타",
};

export function triggerTypeLabel(triggerType: string) {
  return TRIGGER_LABELS[triggerType] ?? triggerType;
}

/**
 * 화면에 보여줄 job 이름.
 *
 * Why: 멀티브랜치 job 이름은 `mb-probe/feature%2Ffoo` 처럼 인코딩된 채로 온다. Jenkins 는 job
 * 이름에 `%` 를 허용하지 않으므로(checkGoodName 이 거부) 한 번 디코딩하는 것이 모호하지 않다.
 *
 * 이 값을 API 요청에 되돌려 넣으면 404 다. 요청에는 항상 서버가 준 원본 `name` 을 쓴다.
 */
export function toJobDisplayName(rawName: string) {
  try {
    return decodeURIComponent(rawName);
  } catch {
    return rawName;
  }
}

/** 소요 시간. 진행 중이면 null 이 오고 0 으로 오지 않는다. */
export function formatDuration(durationMs: number | null) {
  if (durationMs === null) return "—";
  if (durationMs < 1000) return `${durationMs}ms`;

  const totalSeconds = Math.round(durationMs / 1000);
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return minutes === 0 ? `${seconds}초` : `${minutes}분 ${seconds}초`;
}

export function formatBuildTime(timestamp: string) {
  const time = new Date(timestamp);
  if (Number.isNaN(time.getTime())) return timestamp;

  return new Intl.DateTimeFormat("ko-KR", {
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(time);
}

/** AI 분석 화면 단계. `aiAnalysis`가 null 이면 아직 아무도 요청하지 않은 빌드다. */
export type JenkinsAnalysisPhase = "idle" | "running" | "done" | "failed";

const RUNNING_STATUSES = ["PENDING_DELIVERY", "SUBMITTED"];
const DONE_STATUSES = ["RESULT_RECEIVED", "COMPLETED"];

/**
 * Why unknown → failed: 모르는 상태를 진행 중으로 다루면 로딩이 영구히 끝나지 않는다. 실패로
 * 다루면 사용자에게 재요청 경로가 남는다. 예정된 SUPERSEDED·CANCELLED 도 결과 없는 종료 상태라
 * 같은 칸이 맞다.
 */
export function analysisPhase(
  analysis: JenkinsBuildAnalysis | null,
): JenkinsAnalysisPhase {
  if (!analysis) return "idle";
  if (RUNNING_STATUSES.includes(analysis.status)) return "running";
  if (DONE_STATUSES.includes(analysis.status)) return "done";
  return "failed";
}

/** AI 가 준 구조화 필드. 키는 snake_case 이며 가공하지 않는다. */
export type JenkinsAnalysisFacts = {
  label: string;
  value: string;
}[];

const ANALYSIS_FACT_LABELS: [string, string][] = [
  ["summary", "요약"],
  ["failing_file", "실패 위치"],
  ["root_cause", "원인"],
  ["suggested_fix", "제안"],
];

/**
 * `data` 에서 표시할 값만 추린다.
 *
 * Why 관용적으로: 백엔드도 jsonb 를 되읽은 값이라 모양을 보장하지 않는다. 키가 없거나 문자열이
 * 아니면 그 줄만 빠지고 나머지는 보여준다.
 */
export function analysisFacts(
  data: Record<string, unknown> | null,
): JenkinsAnalysisFacts {
  if (!data) return [];

  return ANALYSIS_FACT_LABELS.flatMap(([key, label]) => {
    const value = data[key];
    return typeof value === "string" && value.trim().length > 0
      ? [{ label, value }]
      : [];
  });
}

/** 수동 빌드 파라미터를 어떤 입력 컨트롤로 그릴지. */
export type JenkinsParameterControl = "text" | "boolean" | "choice";

/**
 * Why text fallback: 백엔드가 `OTHER` 를 "화면에서 문자열 입력으로 다룬다"로 정의한다. 모르는
 * 타입도 같은 칸에 넣어 job 전체를 못 쓰게 만들지 않는다.
 *
 * PASSWORD 는 서버가 무조건 400 이라 컨트롤이 필요 없다 — 빌드 버튼 자체를 숨긴다.
 */
export function parameterControl(
  parameter: JenkinsJobParameter,
): JenkinsParameterControl {
  if (parameter.type === "BOOLEAN") return "boolean";
  if (parameter.type === "CHOICE" && parameter.choices?.length) return "choice";
  return "text";
}

/** PASSWORD 파라미터가 있으면 서버가 빌드를 거절한다. */
export function hasPasswordParameter(parameters: JenkinsJobParameter[]) {
  return parameters.some((parameter) => parameter.type === "PASSWORD");
}

const OUTCOME_LABELS: Record<string, string> = {
  INJECTED: "주입됨",
  REINJECTED: "재주입됨",
  ALREADY_INJECTED: "이미 주입됨",
  RECORD_RESTORED: "기록 복원됨",
  REMOVED: "제거됨",
  NOT_INJECTED: "주입되지 않음",
  FAILED: "실패",
  NOT_FOUND: "Jenkins에 없음",
};

const FAILED_OUTCOMES = ["FAILED", "NOT_FOUND"];

export function webhookOutcomeLabel(outcome: string) {
  return OUTCOME_LABELS[outcome] ?? outcome;
}

/** 일괄 주입 중 일부만 실패할 수 있어 job 별로 성패를 갈라 보여준다. */
export function isFailedOutcome(outcome: string) {
  return FAILED_OUTCOMES.includes(outcome);
}

export type JenkinsJobWarning = {
  tone: "warning" | "caution";
  label: string;
  detail: string;
};

/**
 * 주입 상태 경고.
 *
 * `injected`는 Jenkins 실제 설정, `recorded`는 우리 DB 기록이다. 둘이 어긋나면 사용자가 조치해야
 * 한다(§5-2 #6). `recomputed`는 재인덱싱으로 주입이 사라질 수 있는 브랜치 job 이다(§5-2 #7).
 */
export function jobWarnings(job: {
  injected: boolean;
  recorded: boolean;
  recomputed: boolean;
}): JenkinsJobWarning[] {
  const warnings: JenkinsJobWarning[] = [];

  if (!job.injected && job.recorded) {
    warnings.push({
      tone: "warning",
      label: "⚠ 주입 사라짐",
      detail: "Jenkins에서 설정이 사라졌습니다. 재주입이 필요합니다.",
    });
  }
  if (job.injected && !job.recorded) {
    warnings.push({
      tone: "warning",
      label: "⚠ 기록 없음",
      detail: "Jenkins에는 주입돼 있지만 우리 기록이 없습니다. 재주입하면 정리됩니다.",
    });
  }
  if (job.recomputed) {
    warnings.push({
      tone: "caution",
      label: "재인덱싱 주의",
      detail: "브랜치 job이라 재인덱싱되면 주입이 사라질 수 있습니다.",
    });
  }

  return warnings;
}
