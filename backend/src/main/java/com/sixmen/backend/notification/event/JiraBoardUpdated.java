package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * Jira 보드 관련 데이터가 바뀌었다는 신호(스프린트·기한 등 board 단위 위젯 무효화).
 *
 * <p>메인 대시보드가 쓰는 board 단위 조회(my-work·due)를 프론트가 재조회하게 만드는 "사실"만 싣는다.
 * 어떤 REST를 칠지는 프론트가 결정한다(백엔드는 지시하지 않는다).
 *
 * @param action 이벤트 출처 — 웹훅이면 Jira {@code webhookEvent}(예: {@code jira:issue_updated}),
 *               SWR 백그라운드 재적재가 변경을 감지해 발행한 경우 {@code "revalidated"}.
 */
public record JiraBoardUpdated(Long workspaceId, Long boardId, String action, Instant occurredAt)
        implements WorkspaceEvent {

    public static final String TYPE = "jira.board.updated";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(boardId, action);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(Long boardId, String action) {
    }
}
