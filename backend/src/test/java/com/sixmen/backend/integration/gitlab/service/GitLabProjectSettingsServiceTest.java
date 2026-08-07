package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.project.GitLabProjectSettingsResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitLabProjectSettingsServiceTest {

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabProjectSettingsClient client;

    @InjectMocks
    private GitLabProjectSettingsService service;

    @Test
    @DisplayName("프로젝트 설정 조회_실제 응답 값_설정 DTO로 변환한다")
    void settings_success_returnsSettingsResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(1373907L, "gitlab-at"));
        when(client.projectSettings("gitlab-at", 1373907L))
                .thenReturn(new GitLabProjectSettingsClient.GitLabProjectSettingsRecord(
                        1373907L, "main", "https://lab.ssafy.com/s15-webmobile1-sub1/S15P11A502",
                        "merge", "default_on", null, true, true, true));

        GitLabProjectSettingsResponse result = service.settings(20L, 10L);

        assertThat(result.projectId()).isEqualTo(1373907L);
        assertThat(result.mergeMethod()).isEqualTo("merge");
        assertThat(result.squashOption()).isEqualTo("default_on");
        assertThat(result.mergeRequestsTemplate()).isNull();
        assertThat(result.removeSourceBranchAfterMerge()).isTrue();
        assertThat(result.onlyAllowMergeIfAllDiscussionsAreResolved()).isTrue();
    }

    @Test
    @DisplayName("프로젝트 설정 조회_boolean이 null_false로 변환한다")
    void settings_nullBooleans_convertsToFalse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(1373907L, "gitlab-at"));
        when(client.projectSettings("gitlab-at", 1373907L))
                .thenReturn(new GitLabProjectSettingsClient.GitLabProjectSettingsRecord(
                        1373907L, "main", null, null, null, null, null, null, null));

        GitLabProjectSettingsResponse result = service.settings(20L, 10L);

        assertThat(result.removeSourceBranchAfterMerge()).isFalse();
        assertThat(result.onlyAllowMergeIfPipelineSucceeds()).isFalse();
        assertThat(result.onlyAllowMergeIfAllDiscussionsAreResolved()).isFalse();
    }
}
