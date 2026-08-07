package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * GitLab Merge Request가 바뀌었다는 신호(MR 목록·상세 위젯 무효화).
 *
 * @param action GitLab {@code object_attributes.action} 원문. 허용 목록을 두지 않는다 —
 *               GitLab 버전별로 새 action이 와도 알림 경로가 깨지지 않게 하기 위함이다.
 */
public record GitLabMergeRequestEvent(Long workspaceId, Long projectId, Long mrIid, String action,
                                      Instant occurredAt) implements WorkspaceEvent {

    public static final String TYPE = "gitlab.merge_request";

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
