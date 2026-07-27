package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code GET /rest/agile/1.0/board} 응답.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraBoardsResponse(
        int startAt,
        int maxResults,
        int total,
        boolean isLast,
        List<Board> values
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Board(long id, String name, String type, Location location) {
    }

    /** 보드가 속한 프로젝트. 보드에 프로젝트가 없을 수도 있어 null을 허용한다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Location(String projectName, String projectKey) {
    }

    public List<Board> boardsOrEmpty() {
        return values == null ? List.of() : values;
    }
}
