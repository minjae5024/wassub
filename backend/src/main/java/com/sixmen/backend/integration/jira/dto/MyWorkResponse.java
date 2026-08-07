package com.sixmen.backend.integration.jira.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 내 작업 칸반 응답. <b>프론트엔드 계약(§2)과 필드명이 1:1</b>이다.
 *
 * <p>{@code sprint}는 활성 스프린트가 없으면 <b>null</b>이다(오류가 아니다). 프론트는 이때 헤더
 * 요약을 감춘다. {@code null}을 구분해야 하므로 필드 자체는 항상 내려간다.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MyWorkResponse(SprintSummary sprint, List<MyWorkIssueResponse> issues) {

    public static MyWorkResponse withoutSprint() {
        return new MyWorkResponse(null, List.of());
    }

    /**
     * 헤더 진행률용 요약.
     *
     * <p><b>이슈 수는 스프린트 전체 기준</b>이고, 위 {@code issues}는 내게 할당된 것만 담는다.
     * Story Point는 이번 범위에서 제공하지 않는다.
     *
     * @param endDate       {@code yyyy-MM-dd}
     * @param remainingDays 종료일까지 남은 일수. 종료일이 없으면 null
     */
    public record SprintSummary(
            String name,
            String endDate,
            Integer remainingDays,
            int totalIssueCount,
            int doneIssueCount
    ) {
    }
}
