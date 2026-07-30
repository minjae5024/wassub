package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitLabProjectDashboardServiceTest {

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabProjectDashboardClient client;

    @Spy
    private com.sixmen.backend.integration.gitlab.service.mapper.GitLabProjectDashboardMapper mapper =
            new com.sixmen.backend.integration.gitlab.service.mapper.GitLabProjectDashboardMapper();

    @InjectMocks
    private GitLabProjectDashboardService service;

    @Test
    @DisplayName("프로젝트 대시보드 service_프로젝트 조회_필터링된 응답 DTO로 변환한다")
    void project_success_returnsFilteredProjectResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.project("gitlab-at", 502L)).thenReturn(new GitLabProjectDashboardClient.GitLabProjectRecord(
                502L,
                "S15P11A502",
                "s15-webmobile1-sub1/S15P11A502",
                "dashboard project",
                "main",
                "private",
                false,
                Instant.parse("2026-07-25T10:00:00Z"),
                "https://lab.ssafy.com/s15/S15P11A502"
        ));

        GitLabProjectResponse result = service.project(20L, 10L);

        assertThat(result.projectId()).isEqualTo(502L);
        assertThat(result.name()).isEqualTo("S15P11A502");
        assertThat(result.defaultBranch()).isEqualTo("main");
    }

    @Test
    @DisplayName("프로젝트 대시보드 service_언어 조회_맵을 언어 DTO 목록으로 변환한다")
    void languages_success_returnsLanguageResponses() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.languages("gitlab-at", 502L)).thenReturn(Map.of("Java", 98.5, "HTML", 1.5));

        List<GitLabLanguageResponse> result = service.languages(20L, 10L);

        assertThat(result).containsExactlyInAnyOrder(
                new GitLabLanguageResponse("Java", 98.5),
                new GitLabLanguageResponse("HTML", 1.5)
        );
    }

    @Test
    @DisplayName("프로젝트 대시보드 service_이벤트 조회_페이지 DTO로 변환한다")
    void events_success_returnsPageResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.events("gitlab-at", 502L, "pushed", null, null, null, null, 1, 20))
                .thenReturn(new GitLabPageResult<>(
                        List.of(new GitLabProjectDashboardClient.GitLabProjectEventRecord(
                                1L,
                                "pushed to",
                                15L,
                                "commit",
                                "Dashboard",
                                new GitLabProjectDashboardClient.GitLabUserRecord(
                                        30128L, "11kkh19", "김기호", "https://avatar"
                                ),
                                Instant.parse("2026-07-25T10:00:00Z"),
                                new GitLabProjectDashboardClient.GitLabProjectEventPushDataRecord(
                                        2,
                                        "pushed",
                                        "branch",
                                        "abc",
                                        "def",
                                        "refs/heads/main"
                                )
                        )),
                        1,
                        20,
                        1L,
                        1,
                        false
                ));

        assertThat(service.events(20L, 10L, new com.sixmen.backend.workspace.controller.dto.GitLabEventQuery(
                "pushed", null, null, null, null, 1, 20
        )).content()).hasSize(1);
    }
}
