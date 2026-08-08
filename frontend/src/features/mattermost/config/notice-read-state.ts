// 공지 "안 읽음" 계산용 클라이언트 상태. 백엔드에 읽음 상태 API가 없어(명세 §7) 마지막으로 본
// 공지 id를 브라우저 localStorage에 저장한다. 공지 id는 단조 증가(BIGSERIAL)라 id > lastSeen이
// "새 공지"의 정확한 기준이 된다. 기기 간 동기화는 되지 않는다(브라우저 로컬).

const STORAGE_KEY = "wassub:mattermost:last-seen-notice-id";

/** 마지막으로 본 공지 id. 저장된 적 없으면 null(최초 방문). */
export function getLastSeenNoticeId(): number | null {
  if (typeof window === "undefined") return null;
  const raw = window.localStorage.getItem(STORAGE_KEY);
  if (raw === null) return null;
  const parsed = Number(raw);
  return Number.isFinite(parsed) ? parsed : null;
}

export function setLastSeenNoticeId(id: number): void {
  if (typeof window === "undefined") return;
  window.localStorage.setItem(STORAGE_KEY, String(id));
}
