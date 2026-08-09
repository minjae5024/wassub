package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * Mattermost 공지 채널에 새 메시지가 올라왔다는 신호. GMS 분석(최대 15초)을 기다리지 않고,
 * 웹훅 수신 즉시 raw_text에서 로컬 파싱한 title/sourceUrl을 싣는다.
 *
 * <p>이 title은 DB에 저장되지 않는다 — 히스토리 조회용 title은 GMS 분석 결과로 별도 채워진다.
 * 여기 실리는 값은 이 이벤트 발행 시점에만 존재하는 파싱 결과의 사본이다.
 */
public record NoticePostedEvent(Long workspaceId, Long noticeId, String title, String sourceUrl, Instant occurredAt)
        implements WorkspaceEvent {

    public static final String TYPE = "notice.posted";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(noticeId, title, sourceUrl);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(Long noticeId, String title, String sourceUrl) {
    }
}
