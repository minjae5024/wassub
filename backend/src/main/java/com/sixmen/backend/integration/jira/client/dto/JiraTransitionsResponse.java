package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code GET /rest/api/3/issue/{key}/transitions} 응답.
 *
 * <p>현재 상태에서 적용 가능한 전이만 담긴다. 각 전이의 {@code to}가 전이 후 도달할 상태이며,
 * 칸반은 {@code to.statusCategory.key}(new/indeterminate/done)로만 목표 열을 판단한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraTransitionsResponse(List<Transition> transitions) {

    public List<Transition> transitionsOrEmpty() {
        return transitions == null ? List.of() : transitions;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Transition(String id, String name, To to) {
    }

    /** 전이 후 도달 상태. {@code statusCategory}는 이슈 응답과 같은 형태를 재사용한다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record To(String name, JiraIssuesResponse.StatusCategory statusCategory) {
    }
}
