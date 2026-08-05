import { ApiRequestError } from "@/lib/api/http-client";

/** 종료 시각을 "8/10 09:00" 형태로 표시한다. */
export function formatDeadline(iso: string) {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("ko-KR", {
    month: "numeric",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

/** 항목 득표 비율(전체 표 대비, 0~100). */
export function votePercent(voteCount: number, totalVotes: number) {
  if (totalVotes <= 0) return 0;
  return Math.round((voteCount / totalVotes) * 100);
}

export function getPollErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "투표 정보를 처리하지 못했습니다.";
  }
  if (error.status === 400) return "요청이 올바르지 않습니다. 입력을 확인해주세요.";
  if (error.status === 403) return "권한이 없습니다.";
  if (error.status === 404) return "투표를 찾을 수 없습니다.";
  if (error.status === 409) return "이미 종료된 투표입니다.";
  if (error.status === 401) return "로그인이 필요합니다. 다시 로그인해주세요.";
  if (error.status === 0 || error.status >= 500) {
    return "서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.";
  }
  return error.message;
}
