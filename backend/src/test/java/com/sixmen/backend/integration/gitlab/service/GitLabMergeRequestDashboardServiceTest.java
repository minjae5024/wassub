package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabPageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestChangesResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestDetailResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest.GitLabMergeRequestResponse;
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
class GitLabMergeRequestDashboardServiceTest {

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabMergeRequestDashboardClient client;

    @Spy
    private com.sixmen.backend.integration.gitlab.service.mapper.GitLabMergeRequestDashboardMapper mapper =
            new com.sixmen.backend.integration.gitlab.service.mapper.GitLabMergeRequestDashboardMapper();

    @InjectMocks
    private GitLabMergeRequestDashboardService service;

    @Test
    @DisplayName("MR 대시보드 service_상세 조회_필터링된 응답 DTO로 변환한다")
    void detail_success_returnsMergeRequestDetailResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.detail("gitlab-at", 502L, 15L))
                .thenReturn(new GitLabMergeRequestDashboardClient.GitLabMergeRequestDetailRecord(
                        102L,
                        15L,
                        "Login",
                        "opened",
                        new GitLabMergeRequestDashboardClient.GitLabUserRecord(30128L, "11kkh19", "김기호", "https://avatar"),
                        "https://lab.ssafy.com/mr/15",
                        "can_be_merged",
                        "feature/login",
                        "main",
                        List.of(new GitLabMergeRequestDashboardClient.GitLabUserRecord(
                                30129L, "reviewer", "리뷰어", "https://avatar2"
                        )),
                        List.of(new GitLabMergeRequestDashboardClient.GitLabUserRecord(
                                30130L, "reviewer2", "리뷰어2", "https://avatar3"
                        )),
                        false,
                        4,
                        Instant.parse("2026-07-25T10:00:00Z"),
                        Instant.parse("2026-07-25T11:00:00Z"),
                        null,
                        "mergeable",
                        false
                ));

        GitLabMergeRequestDetailResponse result = service.detail(20L, 10L, 15L);

        assertThat(result.iid()).isEqualTo(15L);
        assertThat(result.assignees()).hasSize(1);
        assertThat(result.reviewers()).hasSize(1);
        assertThat(result.userNotesCount()).isEqualTo(4);
        assertThat(result.detailedMergeStatus()).isEqualTo("mergeable");
    }

    @Test
    @DisplayName("MR 대시보드 service_changes 조회_변경 파일 DTO로 변환한다")
    void changes_success_returnsChangeResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.changes("gitlab-at", 502L, 15L))
                .thenReturn(new GitLabMergeRequestDashboardClient.GitLabMergeRequestChangesRecord(
                        102L,
                        15L,
                        List.of(new GitLabMergeRequestDashboardClient.GitLabFileChangeRecord(
                                "A.java", "A.java", false, false, false, "+x"
                        ))
                ));

        GitLabMergeRequestChangesResponse result = service.changes(20L, 10L, 15L);

        assertThat(result.iid()).isEqualTo(15L);
        assertThat(result.changes()).hasSize(1);
    }

    @Test
    @DisplayName("MR 대시보드 service_목록 조회_페이지 DTO로 변환한다")
    void list_success_returnsPageResponse() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.list("gitlab-at", 502L, "opened", null, null, null, 1, 20))
                .thenReturn(new GitLabPageResult<>(
                        List.of(new GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord(
                                102L,
                                15L,
                                "Login",
                                "opened",
                                new GitLabMergeRequestDashboardClient.GitLabUserRecord(
                                        30128L, "11kkh19", "김기호", "https://avatar"
                                ),
                                "https://lab.ssafy.com/mr/15",
                                "cannot_be_merged",
                                "feature/login",
                                "develop",
                                List.of(new GitLabMergeRequestDashboardClient.GitLabUserRecord(
                                        30129L, "assignee", "담당자", "https://avatar2"
                                )),
                                List.of(new GitLabMergeRequestDashboardClient.GitLabUserRecord(
                                        30130L, "reviewer", "리뷰어", "https://avatar3"
                                )),
                                false,
                                7,
                                Instant.parse("2026-07-25T10:00:00Z"),
                                Instant.parse("2026-07-25T11:00:00Z"),
                                "conflict",
                                true,
                                "8271b6322db4bda9c7268a779ca7a1451d7274bf"
                        )),
                        1,
                        20,
                        1L,
                        1,
                        false
                ));

        GitLabPageResponse<GitLabMergeRequestResponse> result = service.list(
                20L,
                10L,
                new com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery(
                        "opened", null, null, null, 1, 20
                )
        );

        assertThat(result.content()).hasSize(1);
        GitLabMergeRequestResponse mergeRequest = result.content().get(0);
        assertThat(mergeRequest.mergeStatus()).isEqualTo("cannot_be_merged");
        assertThat(mergeRequest.sourceBranch()).isEqualTo("feature/login");
        assertThat(mergeRequest.targetBranch()).isEqualTo("develop");
        assertThat(mergeRequest.assignees()).hasSize(1);
        assertThat(mergeRequest.reviewers()).hasSize(1);
        assertThat(mergeRequest.draft()).isFalse();
        assertThat(mergeRequest.userNotesCount()).isEqualTo(7);
        assertThat(mergeRequest.updatedAt()).isEqualTo(Instant.parse("2026-07-25T11:00:00Z"));
        assertThat(mergeRequest.detailedMergeStatus()).isEqualTo("conflict");
        assertThat(mergeRequest.hasConflicts()).isTrue();
    }

    @Test
    @DisplayName("MR 대시보드 service_목록에 assignees·reviewers·notes 누락_빈 목록과 0으로 변환한다")
    void list_missingCollections_returnsEmptyListsAndZeroNotes() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.list("gitlab-at", 502L, "opened", null, null, null, 1, 20))
                .thenReturn(new GitLabPageResult<>(
                        List.of(new GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord(
                                102L, 15L, "Login", "opened", null, "https://lab.ssafy.com/mr/15",
                                null, null, null, null, null, null, null, null, null,
                                null, null, null
                        )),
                        1,
                        20,
                        1L,
                        1,
                        false
                ));

        GitLabMergeRequestResponse mergeRequest = service.list(
                20L,
                10L,
                new com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery(
                        "opened", null, null, null, 1, 20
                )
        ).content().get(0);

        assertThat(mergeRequest.assignees()).isEmpty();
        assertThat(mergeRequest.reviewers()).isEmpty();
        assertThat(mergeRequest.draft()).isFalse();
        assertThat(mergeRequest.userNotesCount()).isZero();
        assertThat(mergeRequest.hasConflicts()).isFalse();
    }

    @Test
    @DisplayName("MR 대시보드 service_리뷰 코멘트가 달린 MR_userNotesCount를 그대로 전달한다")
    void list_withReviewComments_propagatesUserNotesCount() {
        when(contextService.resolve(20L, 10L)).thenReturn(new WorkspaceGitLabContext(502L, "gitlab-at"));
        when(client.list("gitlab-at", 502L, "opened", null, null, null, 1, 20))
                .thenReturn(new GitLabPageResult<>(
                        List.of(new GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord(
                                102L, 15L, "Login", "opened", null, "https://lab.ssafy.com/mr/15",
                                "can_be_merged", null, null, null, null, null, 1, null, null,
                                "mergeable", false, null
                        )),
                        1,
                        20,
                        1L,
                        1,
                        false
                ));

        GitLabMergeRequestResponse mergeRequest = service.list(
                20L,
                10L,
                new com.sixmen.backend.workspace.controller.dto.GitLabMergeRequestQuery(
                        "opened", null, null, null, 1, 20
                )
        ).content().get(0);

        assertThat(mergeRequest.userNotesCount()).isEqualTo(1);
        assertThat(mergeRequest.detailedMergeStatus()).isEqualTo("mergeable");
        assertThat(mergeRequest.hasConflicts()).isFalse();
    }
}
