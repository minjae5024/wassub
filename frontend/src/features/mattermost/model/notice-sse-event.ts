import type { WorkspaceEvent } from "@/features/workspace/model/workspace-event";

// `notice.posted` SSE 이벤트. "공지가 도착했다"는 신호이며 분석 완료가 아니다.
// title은 REST 응답에 없고 이 이벤트에만 실려 오므로, 목록/벨에서 제목을 쓰려면 캐싱해야 한다.
export interface NoticePostedData {
  noticeId: number;
  title: string;
  sourceUrl: string;
}

export type NoticePostedEvent = WorkspaceEvent & {
  type: "notice.posted";
  data: NoticePostedData;
};

export function isNoticePostedEvent(
  event: WorkspaceEvent,
): event is NoticePostedEvent {
  if (
    event.type !== "notice.posted" ||
    !event.data ||
    typeof event.data !== "object"
  ) {
    return false;
  }
  const data = event.data as Partial<NoticePostedData>;
  return (
    typeof data.noticeId === "number" &&
    Number.isFinite(data.noticeId) &&
    typeof data.title === "string" &&
    typeof data.sourceUrl === "string"
  );
}
