package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowItemResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GitLabTeamFlowViewServiceTest {

    private static final long USER_ID = 20L;
    private static final long WORKSPACE_ID = 10L;
    private static final long PROJECT_ID = 1373907L;
    /** 실측 계정. 29958=dutjddnr0916, 30145=minjae5024 */
    private static final long AUTHOR = 29958L;
    private static final long REVIEWER = 30145L;

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabMergeRequestDashboardClient client;

    @InjectMocks
    private GitLabTeamFlowViewService service;

    @BeforeEach
    void setUp() {
        when(contextService.resolve(USER_ID, WORKSPACE_ID))
                .thenReturn(new WorkspaceGitLabContext(PROJECT_ID, "gitlab-pat"));
    }

    @Test
    @DisplayName("팀 흐름 view_재확인 중이라 hasConflicts가 false인 MR_충돌로 센다")
    void teamFlow_conflictWhileRechecking_countsAsConflicted() {
        // 실측(2026-07-29) MR 73: develop이 움직여 merge_status가 cannot_be_merged_recheck이 되면
        // has_conflicts가 false로 떨어지지만 detailed_merge_status는 conflict를 유지한다.
        // 누가 has_conflicts로 되돌리면 이 테스트가 깨진다.
        givenOpenMergeRequests(mergeRequest(73L, "conflict", false, 0, "2026-07-28T17:38:00Z"));

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.conflictedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("팀 흐름 view_사람 코멘트가 달린 MR_commentedCount로 센다")
    void teamFlow_mergeRequestWithUserNotes_countsAsCommented() {
        // Why: blocking_discussions_resolved를 근거로 삼으면 이 값이 항상 0이 된다 —
        // 실측 MR 73건 전부 true인 상수였다.
        givenOpenMergeRequests(
                mergeRequest(53L, "mergeable", false, 1, "2026-07-28T14:08:00Z"),
                mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.commentedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("팀 흐름 view_draft MR_openCount에는 넣고 활성 지표에서는 뺀다")
    void teamFlow_draftMergeRequest_excludedFromActiveMetrics() {
        givenOpenMergeRequests(
                draftOf(mergeRequest(80L, "conflict", false, 3, "2026-07-29T10:00:00Z")),
                mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.openCount()).isEqualTo(2);
        assertThat(result.draftCount()).isEqualTo(1);
        assertThat(result.conflictedCount()).isZero();
        assertThat(result.commentedCount()).isZero();
        assertThat(result.mergeableCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("팀 흐름 view_활성 MR이 draft뿐_머지 준비율을 0으로 둔다")
    void teamFlow_onlyDraftMergeRequests_reportsZeroPercentage() {
        // Why: 0으로 나누는 것을 막는 것도 있지만, 100%를 보여주면 "전부 머지 가능"으로 읽혀
        // 실제로는 아무것도 없다는 사실이 가려진다.
        givenOpenMergeRequests(draftOf(mergeRequest(80L, "mergeable", false, 0, "2026-07-29T10:00:00Z")));

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.mergeReadyPercentage()).isZero();
    }

    @Test
    @DisplayName("팀 흐름 view_활성 5건 중 1건 머지 가능_반올림해서 20을 내려준다")
    void teamFlow_mergeReadyPercentage_isRoundedOnServer() {
        givenOpenMergeRequests(
                mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z"),
                mergeRequest(78L, "conflict", true, 0, "2026-07-28T09:00:00Z"),
                mergeRequest(73L, "conflict", false, 1, "2026-07-27T09:00:00Z"),
                mergeRequest(68L, "conflict", true, 0, "2026-07-26T09:00:00Z"),
                mergeRequest(67L, "unchecked", false, 0, "2026-07-25T09:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.mergeReadyPercentage()).isEqualTo(20);
        assertThat(result.conflictedCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("팀 흐름 view_items_createdAt 오래된 순으로 전체를 담는다")
    void teamFlow_items_areOldestCreatedFirstAndNotCapped() {
        // Why: 5건 제한이 없다. 병목 판정을 서버가 하지 않고 오래 열린 MR을 위에 둔다.
        givenOpenMergeRequests(
                createdAt(mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z"), "2026-07-26T00:00:00Z"),
                createdAt(mergeRequest(78L, "conflict", true, 0, "2026-07-28T09:00:00Z"), "2026-07-25T00:00:00Z"),
                createdAt(mergeRequest(73L, "conflict", false, 0, "2026-07-27T09:00:00Z"), "2026-07-24T00:00:00Z"),
                createdAt(mergeRequest(68L, "conflict", true, 0, "2026-07-26T09:00:00Z"), "2026-07-23T00:00:00Z"),
                createdAt(mergeRequest(67L, "unchecked", false, 0, "2026-07-25T09:00:00Z"), "2026-07-22T00:00:00Z"),
                createdAt(mergeRequest(66L, "unchecked", false, 0, "2026-07-24T09:00:00Z"), "2026-07-21T00:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).hasSize(6);
        assertThat(result.items())
                .extracting(GitLabTeamFlowItemResponse::iid)
                .containsExactly(66L, 67L, 68L, 73L, 78L, 79L);
    }

    @Test
    @DisplayName("팀 흐름 view_items_draft를 제외한다")
    void teamFlow_items_excludeDrafts() {
        givenOpenMergeRequests(
                draftOf(createdAt(mergeRequest(66L, "mergeable", false, 0, "2026-07-24T09:00:00Z"),
                        "2026-07-21T00:00:00Z")),
                createdAt(mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z"), "2026-07-26T00:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.items())
                .extracting(GitLabTeamFlowItemResponse::iid)
                .containsExactly(79L);
        assertThat(result.draftCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("팀 흐름 view_items_MR 상세 필드와 sha를 담는다")
    void teamFlow_items_carryDetailFieldsAndSha() {
        givenOpenMergeRequests(
                reviewedBy(createdAt(mergeRequest(53L, "mergeable", false, 1, "2026-07-28T14:08:00Z"),
                        "2026-07-25T08:00:00Z")));

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        GitLabTeamFlowItemResponse item = result.items().get(0);
        assertThat(item.iid()).isEqualTo(53L);
        assertThat(item.title()).isEqualTo("MR 53");
        assertThat(item.webUrl()).isEqualTo("https://lab.ssafy.com/mr/53");
        assertThat(item.sourceBranch()).isEqualTo("feature/53");
        assertThat(item.targetBranch()).isEqualTo("develop");
        assertThat(item.author().userId()).isEqualTo(AUTHOR);
        assertThat(item.reviewers()).extracting(user -> user.userId()).containsExactly(REVIEWER);
        assertThat(item.userNotesCount()).isEqualTo(1);
        assertThat(item.detailedMergeStatus()).isEqualTo("mergeable");
        assertThat(item.sha()).isEqualTo("sha53");
        assertThat(item.createdAt()).isEqualTo(Instant.parse("2026-07-25T08:00:00Z"));
        assertThat(item.updatedAt()).isEqualTo(Instant.parse("2026-07-28T14:08:00Z"));
    }

    @Test
    @DisplayName("팀 흐름 view_리뷰어가 지정된 MR_reviewerAssignedCount로 센다")
    void teamFlow_mergeRequestWithReviewer_countsAsReviewerAssigned() {
        givenOpenMergeRequests(
                reviewedBy(mergeRequest(78L, "conflict", true, 0, "2026-07-28T09:00:00Z")),
                mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.reviewerAssignedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("팀 흐름 view_열린 MR이 없음_0으로 채운 정상 응답을 반환한다")
    void teamFlow_noOpenMergeRequests_returnsZeroedResponse() {
        givenOpenMergeRequests();

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.openCount()).isZero();
        assertThat(result.draftCount()).isZero();
        assertThat(result.conflictedCount()).isZero();
        assertThat(result.commentedCount()).isZero();
        assertThat(result.mergeableCount()).isZero();
        assertThat(result.reviewerAssignedCount()).isZero();
        assertThat(result.mergeReadyPercentage()).isZero();
        assertThat(result.items()).isEmpty();
    }

    @Test
    @DisplayName("팀 흐름 view_createdAt이 없는 MR_items 뒤로 밀린다")
    void teamFlow_missingCreatedAt_sortsLast() {
        givenOpenMergeRequests(
                createdAt(mergeRequest(80L, "mergeable", false, 0, "2026-07-29T10:00:00Z"), null),
                createdAt(mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z"), "2026-07-26T00:00:00Z")
        );

        GitLabTeamFlowResponse result = service.teamFlow(USER_ID, WORKSPACE_ID);

        assertThat(result.items())
                .extracting(GitLabTeamFlowItemResponse::iid)
                .containsExactly(79L, 80L);
    }

    @Test
    @DisplayName("팀 흐름 view_GitLab 호출_열린 MR 목록 1회만 부른다")
    void teamFlow_callsGitLabOnceForOpenMergeRequests() {
        givenOpenMergeRequests(mergeRequest(79L, "mergeable", false, 0, "2026-07-29T09:00:00Z"));

        service.teamFlow(USER_ID, WORKSPACE_ID);

        verify(client).list(
                eq("gitlab-pat"), eq(PROJECT_ID), eq("opened"), any(), any(), any(), eq(1), eq(100));
        verifyNoMoreInteractions(client);
    }

    private void givenOpenMergeRequests(GitLabMergeRequestRecord... mergeRequests) {
        List<GitLabMergeRequestRecord> content = List.of(mergeRequests);
        when(client.list(any(), anyLong(), eq("opened"), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(content, 1, 100, (long) content.size(), 1, false));
    }

    private GitLabMergeRequestRecord mergeRequest(
            long iid,
            String detailedMergeStatus,
            boolean hasConflicts,
            int userNotesCount,
            String updatedAt
    ) {
        return new GitLabMergeRequestRecord(
                900_000L + iid,
                iid,
                "MR " + iid,
                "opened",
                user(AUTHOR),
                "https://lab.ssafy.com/mr/" + iid,
                null,
                "feature/" + iid,
                "develop",
                List.of(user(AUTHOR)),
                List.of(),
                false,
                userNotesCount,
                Instant.parse("2026-07-20T00:00:00Z"),
                Instant.parse(updatedAt),
                detailedMergeStatus,
                hasConflicts,
                "sha" + iid
        );
    }

    private GitLabMergeRequestRecord reviewedBy(GitLabMergeRequestRecord base) {
        return copyOf(base, base.draft(), List.of(user(REVIEWER)), base.updatedAt());
    }

    private GitLabMergeRequestRecord draftOf(GitLabMergeRequestRecord base) {
        return copyOf(base, true, base.reviewers(), base.updatedAt());
    }

    private GitLabMergeRequestRecord createdAt(GitLabMergeRequestRecord base, String createdAt) {
        return new GitLabMergeRequestRecord(
                base.mergeRequestId(), base.iid(), base.title(), base.state(), base.author(),
                base.webUrl(), base.mergeStatus(), base.sourceBranch(), base.targetBranch(),
                base.assignees(), base.reviewers(), base.draft(), base.userNotesCount(),
                createdAt == null ? null : Instant.parse(createdAt), base.updatedAt(),
                base.detailedMergeStatus(), base.hasConflicts(), base.sha()
        );
    }

    private GitLabMergeRequestRecord copyOf(
            GitLabMergeRequestRecord base,
            Boolean draft,
            List<GitLabUserRecord> reviewers,
            Instant updatedAt
    ) {
        return new GitLabMergeRequestRecord(
                base.mergeRequestId(), base.iid(), base.title(), base.state(), base.author(),
                base.webUrl(), base.mergeStatus(), base.sourceBranch(), base.targetBranch(),
                base.assignees(), reviewers, draft, base.userNotesCount(),
                base.createdAt(), updatedAt, base.detailedMergeStatus(), base.hasConflicts(),
                base.sha()
        );
    }

    private GitLabUserRecord user(long id) {
        return new GitLabUserRecord(id, "user" + id, "사용자" + id, "https://avatar/" + id);
    }
}
