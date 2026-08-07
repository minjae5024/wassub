package com.sixmen.backend.integration.gitlab.service.dto.dashboard.common;

import java.util.List;

public record GitLabPageResponse<T>(
        List<T> content,
        int page,
        int size,
        Long totalElements,
        Integer totalPages,
        boolean hasNext
) {
}
