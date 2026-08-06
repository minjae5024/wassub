import { ApiRequestError } from "@/lib/api/http-client";

function pad(value: number) {
  return String(value).padStart(2, "0");
}

/** 오늘 로컬 날짜를 yyyy-MM-dd로. ISO 날짜 문자열끼리 비교하려고 쓴다. */
function todayIso() {
  const now = new Date();
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** 마감일 yyyy-MM-dd → 오늘 기준 D-day. 오늘=D-DAY, 미래=D-n, 지남=D+n. */
export function formatDday(iso: string) {
  const [year, month, day] = iso.split("-").map(Number);
  if (!year || !month || !day) return iso;
  const due = new Date(year, month - 1, day);
  const now = new Date();
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  // 로컬 자정 기준 일수 차. DST로 23/25시간이 되어도 round로 보정된다.
  const diffDays = Math.round((due.getTime() - today.getTime()) / 86_400_000);
  if (diffDays === 0) return "D-DAY";
  return diffDays > 0 ? `D-${diffDays}` : `D+${-diffDays}`;
}

/** 마감일이 오늘 이전이면 지남. ISO 날짜 문자열은 사전순 비교가 곧 시간순이다. */
export function isOverdue(iso: string) {
  return iso < todayIso();
}

export function getTodoErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "할 일을 처리하지 못했습니다.";
  }
  if (error.status === 400) return "입력이 올바르지 않습니다.";
  if (error.status === 403) return "권한이 없습니다.";
  if (error.status === 404) return "할 일을 찾을 수 없습니다.";
  if (error.status === 409) return "할 일 개수가 상한을 초과했습니다.";
  if (error.status === 401) return "로그인이 필요합니다. 다시 로그인해주세요.";
  if (error.status === 0 || error.status >= 500) {
    return "서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.";
  }
  return error.message;
}
