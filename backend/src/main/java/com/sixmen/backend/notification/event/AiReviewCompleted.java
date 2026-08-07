package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * AI 리뷰 결과가 준비됐다는 신호.
 *
 * <p>{@link GitLabMergeRequestEvent}("MR이 바뀌었다")와 목적이 다르다 — 이쪽은 "AI 리뷰를 조회할 수
 * 있다"는 알림이라 프런트가 다르게 반응한다.
 *
 * <p><b>리뷰 본문을 싣지 않는다.</b> SSE는 best-effort라 놓치거나 재연결 중이면 유실된다. 본문을
 * 실으면 놓친 사용자가 결과를 영영 못 본다 — {@code jobId}만 주고 REST로 조회하게 한다.
 */
public record AiReviewCompleted(Long workspaceId, String jobId, Long mrIid, Instant occurredAt)
        implements WorkspaceEvent {

    public static final String TYPE = "ai.review.completed";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(jobId, mrIid);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(String jobId, Long mrIid) {
    }
}
