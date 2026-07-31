package com.sixmen.backend.ai.notice.event;

/** 공지 분석 이력이 PENDING으로 저장된 직후 발행된다. 리스너는 커밋 이후에만 이 이벤트를 받는다. */
public record NoticeSavedEvent(Long noticeId) {
}
