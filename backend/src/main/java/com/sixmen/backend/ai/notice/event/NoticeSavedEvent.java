package com.sixmen.backend.ai.notice.event;

/**
 * 공지 분석 이력이 PENDING으로 저장된 직후 발행된다. 리스너는 커밋 이후에만 이 이벤트를 받는다.
 *
 * <p>{@code title}/{@code sourceUrl}/{@code classNumber}는 DB에 저장되지 않는 값이다(title은 SSE
 * 전용, AI 분석 완료 후에야 DB에 반영됨) — SSE 팬아웃 리스너가 DB를 다시 조회하지 않고 이 이벤트
 * 필드만으로 알림을 구성할 수 있도록 파싱 시점 값을 그대로 실어 보낸다.
 */
public record NoticeSavedEvent(Long noticeId, String title, String sourceUrl, Integer classNumber) {
}
