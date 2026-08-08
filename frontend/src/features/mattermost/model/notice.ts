// Mattermost 공지 도메인/표시 모델.
// 백엔드 `NoticeAnalysisResponse`(GET /api/ai/notices)를 그대로 반영한다.
// 주의: summary/keywords/actionRequired/deadline/analyzedAt/sourceUrl은 모두 null 가능하다.

export type NoticeAnalysisStatus =
  | "PENDING"
  | "SUCCESS"
  | "FAILED"
  | "DISPATCH_FAILED";

export interface NoticeAnalysis {
  id: number;
  channelId: string;
  classNumber: number | null; // null = 전체공지, 1~7 = 해당 반
  sourceUrl: string | null; // 원문 퍼머링크. null이면 "원문 보기" 링크를 만들지 않는다.
  status: NoticeAnalysisStatus;
  summary: string | null; // status !== "SUCCESS"면 null
  keywords: string[] | null;
  actionRequired: boolean | null;
  deadline: string | null; // YYYY-MM-DD (시각 없음)
  createdAt: string; // ISO-8601 UTC
  analyzedAt: string | null; // ISO-8601 UTC
}

export const NOTICE_ANALYSIS_STATUSES: NoticeAnalysisStatus[] = [
  "PENDING",
  "SUCCESS",
  "FAILED",
  "DISPATCH_FAILED",
];

/** classNumber → 화면 라벨. null이면 전체공지. */
export function classNumberLabel(classNumber: number | null): string {
  return classNumber === null ? "전체 공지" : `${classNumber}반 공지`;
}

/** 분석이 아직 진행 중인지. PENDING은 "분석 중"으로 표시하고 폴링하지 않는다. */
export function isAnalysisPending(status: NoticeAnalysisStatus): boolean {
  return status === "PENDING";
}

/** 분석 실패(FAILED/DISPATCH_FAILED). 화면은 원문 링크만 노출한다. */
export function isAnalysisFailed(status: NoticeAnalysisStatus): boolean {
  return status === "FAILED" || status === "DISPATCH_FAILED";
}

const STATUS_LABEL: Record<NoticeAnalysisStatus, string> = {
  PENDING: "분석 중",
  SUCCESS: "분석 완료",
  FAILED: "분석 실패",
  DISPATCH_FAILED: "분석 실패",
};

export function statusLabel(status: NoticeAnalysisStatus): string {
  return STATUS_LABEL[status];
}

/**
 * deadline(YYYY-MM-DD)을 오늘 기준 D-day 문자열로. 마감일이 없으면 null.
 * 로컬 자정 기준으로 일수 차이만 센다("D-2" / "D-DAY" / "D+1").
 */
export function deadlineDDay(
  deadline: string | null,
  now: Date = new Date(),
): string | null {
  if (!deadline) return null;
  const target = new Date(`${deadline}T00:00:00`);
  if (Number.isNaN(target.getTime())) return null;
  const startOfToday = new Date(
    now.getFullYear(),
    now.getMonth(),
    now.getDate(),
  );
  const diffDays = Math.round(
    (target.getTime() - startOfToday.getTime()) / 86_400_000,
  );
  if (diffDays === 0) return "D-DAY";
  return diffDays > 0 ? `D-${diffDays}` : `D+${Math.abs(diffDays)}`;
}

/** ISO-8601 시각을 "방금 전 / N분 전 / N시간 전 / N일 전"으로. 그 이상은 날짜. */
export function formatReceivedAt(
  iso: string,
  now: Date = new Date(),
): string {
  const at = new Date(iso);
  if (Number.isNaN(at.getTime())) return "";
  const diffMs = now.getTime() - at.getTime();
  if (diffMs < 0) return "방금 전";
  const minutes = Math.floor(diffMs / 60_000);
  if (minutes < 1) return "방금 전";
  if (minutes < 60) return `${minutes}분 전`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}시간 전`;
  const days = Math.floor(hours / 24);
  if (days < 7) return `${days}일 전`;
  return at.toLocaleDateString("ko-KR", {
    year: "numeric",
    month: "long",
    day: "numeric",
  });
}
