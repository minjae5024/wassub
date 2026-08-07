package com.sixmen.backend.integration.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GitLabDashboardDtoTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("GitLab 페이지 응답_total 헤더 없음_null total과 다음 페이지 여부를 직렬화한다")
    void pageResponse_withoutTotals_keepsTotalsNull() throws Exception {
        String json = objectMapper.writeValueAsString(
                new GitLabPageResponse<>(List.of("item"), 1, 20, null, null, true));

        assertThat(json).contains("\"totalElements\":null", "\"hasNext\":true");
    }
}
