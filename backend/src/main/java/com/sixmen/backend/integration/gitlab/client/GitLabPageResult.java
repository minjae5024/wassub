package com.sixmen.backend.integration.gitlab.client;

import java.util.List;

public record GitLabPageResult<T>(
        List<T> content,
        int page,
        int size,
        Long totalElements,
        Integer totalPages,
        boolean hasNext
) {
}
