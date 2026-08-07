package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * MR에 코멘트가 달렸다는 신호.
 *
 * <p>코멘트 본문·작성자·note id를 싣지 않는다 — 프런트는 이 신호를 받고 상세 API를 다시 불러
 * {@code discussions}를 통째로 받는다. 본문을 SSE로 보내면 상세 응답과 두 벌이 되어 어긋난다.
 *
 * @param action GitLab {@code object_attributes.action} — {@code create} 또는 {@code update}.
 */
public record GitLabNoteEvent(Long workspaceId, Long projectId, Long mrIid, String action,
                              Instant occurredAt) implements WorkspaceEvent {

    public static final String TYPE = "gitlab.note";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(projectId, mrIid, action);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(Long projectId, Long mrIid, String action) {
    }
}
