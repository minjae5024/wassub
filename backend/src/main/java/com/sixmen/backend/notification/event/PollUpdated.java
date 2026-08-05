package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * 워크스페이스 투표가 바뀌었다는 신호(생성·투표·삭제). 프론트가 투표 목록/상세를 재조회하게 만드는
 * "사실"만 싣는다 — 어떤 REST를 칠지는 프론트가 결정한다.
 *
 * @param action {@code "created"} | {@code "voted"} | {@code "deleted"}
 */
public record PollUpdated(Long workspaceId, Long pollId, String action, Instant occurredAt)
        implements WorkspaceEvent {

    public static final String TYPE = "poll.updated";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(pollId, action);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(Long pollId, String action) {
    }
}
