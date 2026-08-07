package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code GET /rest/agile/1.0/board/{boardId}/sprint?state=active} 응답.
 *
 * <p>{@code values}가 비어 있으면 진행 중인 스프린트가 없는 <b>정상 상태</b>다(오류가 아니다).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraSprintsResponse(List<Sprint> values) {

    /**
     * @param goal      목표. 미설정이면 Jira가 빈 문자열을 준다
     * @param startDate ISO 8601 UTC 문자열. 그대로 프론트에 전달한다
     * @param endDate   ISO 8601 UTC 문자열. D-day 계산 시 Asia/Seoul로 변환해야 한다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Sprint(
            long id,
            String name,
            String state,
            String goal,
            String startDate,
            String endDate
    ) {
    }

    public List<Sprint> sprintsOrEmpty() {
        return values == null ? List.of() : values;
    }
}
