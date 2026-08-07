package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * 모든 도구 알림의 공통 루트. SSE 메시지 JSON {@code { type, workspaceId, occurredAt, data }}로
 * 직렬화된다(계약: {@code docs/flows/sse-notification.md}).
 *
 * <p><b>sealed</b>다 — 새 도구 이벤트를 추가할 때 여기 {@code permits}에 등록한다(팀 문서 ADR-0009).
 * SSE 인프라({@code notification/sse})는 이 인터페이스만 알고 구체 타입을 모른다 — {@code type}/
 * {@code data}만 그대로 실어 전달하므로, 발행자/이벤트가 늘어도 인프라는 바뀌지 않는다.
 */

public sealed interface WorkspaceEvent
        permits JiraBoardUpdated, GitLabMergeRequestEvent, GitLabNoteEvent, AiReviewCompleted , CicdBuildEvent, PollUpdated,
        JenkinsAnalysisCompleted, NoticePostedEvent {


    /** SSE {@code event:} 이름이자 프론트 분기 키(예: {@code jira.board.updated}). */
    String type();

    /** SSE 채널 라우팅 키. 이 워크스페이스에 열린 연결로만 전달된다. */
    Long workspaceId();

    Instant occurredAt();

    /** SSE 메시지의 {@code data} 필드가 되는 페이로드(식별자 + 액션 정도만). */
    Object data();
}
