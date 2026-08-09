import { getJson, postWithoutBody } from "@/lib/api/http-client";
import {
  NOTICE_ANALYSIS_STATUSES,
  type NoticeAnalysis,
  type NoticeAnalysisStatus,
} from "@/features/mattermost/model/notice";

export interface MattermostLinkCode {
  linkCode: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function asNullableString(value: unknown): string | null {
  if (value === null || value === undefined) return null;
  if (typeof value !== "string") {
    throw new TypeError("Invalid notice string field");
  }
  return value;
}

function asNullableStringArray(value: unknown): string[] | null {
  if (value === null || value === undefined) return null;
  if (!Array.isArray(value) || value.some((item) => typeof item !== "string")) {
    throw new TypeError("Invalid notice keywords");
  }
  return value as string[];
}

function parseNotice(value: unknown): NoticeAnalysis {
  if (
    !isRecord(value) ||
    typeof value.id !== "number" ||
    typeof value.channelId !== "string" ||
    !(value.classNumber === null || typeof value.classNumber === "number") ||
    typeof value.status !== "string" ||
    !NOTICE_ANALYSIS_STATUSES.includes(value.status as NoticeAnalysisStatus) ||
    !(value.actionRequired === null || typeof value.actionRequired === "boolean") ||
    typeof value.createdAt !== "string"
  ) {
    throw new TypeError("Invalid notice analysis response");
  }

  return {
    id: value.id,
    channelId: value.channelId,
    classNumber: value.classNumber,
    sourceUrl: asNullableString(value.sourceUrl),
    status: value.status as NoticeAnalysisStatus,
    summary: asNullableString(value.summary),
    keywords: asNullableStringArray(value.keywords),
    actionRequired: value.actionRequired,
    deadline: asNullableString(value.deadline),
    createdAt: value.createdAt,
    analyzedAt: asNullableString(value.analyzedAt),
  };
}

function parseNotices(value: unknown): NoticeAnalysis[] {
  if (!Array.isArray(value)) {
    throw new TypeError("Invalid notices response");
  }
  return value.map(parseNotice);
}

function parseLinkCode(value: unknown): MattermostLinkCode {
  if (!isRecord(value) || typeof value.linkCode !== "string") {
    throw new TypeError("Invalid mattermost link code response");
  }
  return { linkCode: value.linkCode };
}

/** 전체공지 + 내 반 공지를 최신순으로. 반 필터링은 서버가 한다. */
export async function getNotices(signal?: AbortSignal) {
  const response = await getJson("/api/ai/notices", parseNotices, { signal });
  return response.data;
}

export async function getNotice(id: number, signal?: AbortSignal) {
  const response = await getJson(
    `/api/ai/notices/${id}`,
    parseNotice,
    { signal },
  );
  return response.data;
}

/**
 * Mattermost 페어링 코드 재발급(POST). 호출할 때마다 새 코드로 바뀌고 이전 코드는 무효화된다.
 * 코드는 이 응답에서만 볼 수 있다(서버는 해시만 저장) — 재조회 불가.
 */
export async function issueMattermostLinkCode(signal?: AbortSignal) {
  const response = await postWithoutBody(
    "/api/me/mattermost-link-code",
    parseLinkCode,
    { signal },
  );
  return response.data;
}
