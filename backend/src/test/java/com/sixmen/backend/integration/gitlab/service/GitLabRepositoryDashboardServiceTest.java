package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabFileChangeResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.repository.GitLabCommitDetailResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitLabRepositoryDashboardServiceTest {

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabRepositoryDashboardClient client;

    @Spy
    private com.sixmen.backend.integration.gitlab.service.mapper.GitLabRepositoryDashboardMapper mapper =
            new com.sixmen.backend.integration.gitlab.service.mapper.GitLabRepositoryDashboardMapper();

    @InjectMocks
    private GitLabRepositoryDashboardService service;

    @Test
    @DisplayName("저장소 대시보드 service_커밋 상세_필터링된 응답 DTO로 변환한다")
    void detail_success_returnsCommitDetailResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.commitDetail("gitlab-at", 502L, "abc"))
                .thenReturn(new GitLabRepositoryDashboardClient.GitLabCommitDetailRecord(
                        "abc",
                        "abc",
                        "feat",
                        "feat: dashboard",
                        "kim",
                        "kim@example.com",
                        "kim",
                        "kim@example.com",
                        Instant.parse("2026-07-25T10:00:00Z"),
                        Instant.parse("2026-07-25T10:05:00Z"),
                        "https://lab.ssafy.com/commit/abc",
                        new GitLabRepositoryDashboardClient.GitLabCommitStatsRecord(10, 2, 12)
                ));

        GitLabCommitDetailResponse result = service.detail(20L, 10L, "abc");

        assertThat(result.sha()).isEqualTo("abc");
        assertThat(result.stats().total()).isEqualTo(12);
    }

    @Test
    @DisplayName("저장소 대시보드 service_diff 조회_파일 변경 DTO 목록으로 변환한다")
    void diff_success_returnsFileChangeResponses() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.diff("gitlab-at", 502L, "abc"))
                .thenReturn(List.of(new GitLabRepositoryDashboardClient.GitLabFileChangeRecord(
                        "A.java", "A.java", false, false, false, "+x"
                )));

        List<GitLabFileChangeResponse> result = service.diff(20L, 10L, "abc");

        assertThat(result).containsExactly(new GitLabFileChangeResponse(
                "A.java", "A.java", false, false, false, "+x"
        ));
    }

    @Test
    @DisplayName("저장소 대시보드 service_브랜치 조회_페이지 DTO로 변환한다")
    void branches_success_returnsPageResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.branches("gitlab-at", 502L, "main", null, null, 1, 20))
                .thenReturn(new GitLabPageResult<>(
                        List.of(new GitLabRepositoryDashboardClient.GitLabBranchRecord(
                                "main",
                                new GitLabRepositoryDashboardClient.GitLabBranchCommitRecord(
                                        "abc", "abc", "feat", "kim", Instant.parse("2026-07-25T10:00:00Z")
                                ),
                                false,
                                true,
                                true,
                                true,
                                true,
                                true,
                                "https://lab.ssafy.com/branch/main"
                        )),
                        1,
                        20,
                        null,
                        null,
                        false
                ));

        assertThat(service.branches(
                20L,
                10L,
                new com.sixmen.backend.workspace.controller.dto.GitLabBranchQuery("main", null, null, 1, 20)
        ).content()).hasSize(1);
    }
}
