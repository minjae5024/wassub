package com.sixmen.backend.notification.event;

import java.time.Instant;

/**
 * Jenkins 빌드 로그의 AI 분석 결과가 준비됐다는 신호.
 *
 * <p>{@link CicdBuildEvent}("빌드가 끝났다")와 목적이 다르다 — 이쪽은 사용자가 분석 버튼을 누른 뒤
 * 결과가 도착했다는 알림이라 프런트가 3단 상세 카드만 다시 읽는다.
 *
 * <p><b>분석 본문을 싣지 않는다.</b> {@link AiReviewCompleted}와 같은 이유로 SSE는 best-effort라
 * 놓치면 유실되고, 로그 요약을 알림 경로로 흘리지 않기로 했다(ADR-0018). 식별자만 주고 빌드 상세
 * 조회({@code GET .../builds/{buildNumber}})의 {@code aiAnalysis}로 읽게 한다.
 */
public record JenkinsAnalysisCompleted(Long workspaceId, String jobId, String jobName,
                                       int buildNumber, Instant occurredAt)
        implements WorkspaceEvent {

    public static final String TYPE = "jenkins.analysis.completed";

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public Object data() {
        return new Data(jobId, jobName, buildNumber);
    }

    /** SSE 메시지의 {@code data} 필드. */
    public record Data(String jobId, String jobName, int buildNumber) {
    }
}
