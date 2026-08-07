package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * Jenkins 빌드가 끝났다는 신호. FINALIZED phase만 이 이벤트가 된다(ADR-0010 결정 4).
 *
 * @param jobName     Jenkins job full name. 폴더 안이면 {@code my-folder/be-ci} 형태
 * @param buildNumber 빌드 번호
 * @param status      Jenkins가 보낸 값 그대로 — {@code SUCCESS} | {@code FAILURE} |
 *                    {@code UNSTABLE} | {@code NOT_BUILT} | {@code ABORTED}. 소문자로 매핑하면 표현할 수 없는 값이 생긴다
 * @param logUrl      Jenkins 콘솔 로그 페이지. 로그 <b>본문</b>은 싣지 않는다(ADR-0009 결정 9)
 */
public record CicdBuildEvent(Long workspaceId, String jobName, int buildNumber, String status,
                             String logUrl, Instant occurredAt) implements WorkspaceEvent {

    public static final String TYPE = "cicd.build";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(jobName, buildNumber, status, logUrl);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(String jobName, int buildNumber, String status, String logUrl) {
    }
}
