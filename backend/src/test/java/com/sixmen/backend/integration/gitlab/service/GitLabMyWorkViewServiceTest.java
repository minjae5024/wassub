package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkReason;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkResponse;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
class GitLabMyWorkViewServiceTest {

    private static final long USER_ID = 20L;
    private static final long WORKSPACE_ID = 10L;
    private static final long PROJECT_ID = 1373907L;
    /** 실측 계정. 30128=11kkh19, 29958=dutjddnr0916, 30145=minjae5024 */
    private static final long VIEWER = 30128L;
    private static final long OTHER = 29958L;

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabMergeRequestDashboardClient client;

    @Mock
    private UserToolAccountRepository accountRepository;

    @Mock
    private UserToolAccount viewerAccount;

    @InjectMocks
    private GitLabMyWorkViewService service;

    @BeforeEach
    void setUp() {
        when(contextService.resolve(USER_ID, WORKSPACE_ID))
                .thenReturn(new WorkspaceGitLabContext(PROJECT_ID, "gitlab-pat"));
        when(viewerAccount.getProviderUserId()).thenReturn(Long.toString(VIEWER));
        when(accountRepository.findByUserIdAndProvider(USER_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(viewerAccount));
    }

    @Test
    @DisplayName("내 차례 view_재확인 중이라 hasConflicts가 false인 내 MR_CONFLICT로 분류한다")
    void myWork_conflictWhileRechecking_classifiesAsConflict() {
        // 실측(2026-07-29) MR 73: develop이 움직여 merge_status가 cannot_be_merged_recheck이 되면
        // has_conflicts가 false로 떨어지지만 detailed_merge_status는 conflict를 유지한다.
        givenOpenMergeRequests(mergeRequest(73L, VIEWER, "conflict", false, 0, "2026-07-28T17:38:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).singleElement()
                .satisfies(item -> assertThat(item.reason()).isEqualTo(GitLabMyWorkReason.CONFLICT));
    }

    @Test
    @DisplayName("내 차례 view_머지 상태가 unchecked인 내 MR_IN_PROGRESS로 목록에 남긴다")
    void myWork_uncheckedMergeStatus_keepsItemAsInProgress() {
        // 실측 MR 79: GitLab이 아직 판정하지 않은 상태. 버리면 화면에서 조용히 사라진다.
        givenOpenMergeRequests(mergeRequest(79L, VIEWER, "unchecked", false, 0, "2026-07-29T09:00:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.reason()).isEqualTo(GitLabMyWorkReason.IN_PROGRESS);
                    assertThat(item.detailedMergeStatus()).isEqualTo("unchecked");
                });
    }

    @Test
    @DisplayName("내 차례 view_판정하지 못한 MR_actionableCount에서 제외한다")
    void myWork_inProgressItem_isExcludedFromActionableCount() {
        givenOpenMergeRequests(mergeRequest(79L, VIEWER, "unchecked", false, 0, "2026-07-29T09:00:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.actionableCount()).isZero();
        assertThat(result.items()).hasSize(1);
    }

    @Test
    @DisplayName("내 차례 view_리뷰 코멘트가 달린 내 MR_REPLY_NEEDED로 분류한다")
    void myWork_mergeableWithReviewComment_classifiesAsReplyNeeded() {
        givenOpenMergeRequests(mergeRequest(53L, VIEWER, "mergeable", false, 1, "2026-07-28T14:08:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).singleElement()
                .satisfies(item -> {
                    assertThat(item.reason()).isEqualTo(GitLabMyWorkReason.REPLY_NEEDED);
                    assertThat(item.userNotesCount()).isEqualTo(1);
                });
    }

    @Test
    @DisplayName("내 차례 view_남의 MR에 내가 리뷰어_REVIEW_REQUESTED로 분류하고 머지 상태를 보지 않는다")
    void myWork_reviewerOnOthersMergeRequest_classifiesAsReviewRequested() {
        givenOpenMergeRequests(reviewedByViewer(79L, OTHER, "unchecked"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).singleElement()
                .satisfies(item -> assertThat(item.reason())
                        .isEqualTo(GitLabMyWorkReason.REVIEW_REQUESTED));
    }

    @Test
    @DisplayName("내 차례 view_역할별 건수_작성자와 리뷰어를 분리해 센다")
    void myWork_mixedInvolvement_countsRolesSeparately() {
        givenOpenMergeRequests(
                mergeRequest(73L, VIEWER, "conflict", false, 0, "2026-07-28T17:38:00Z"),
                reviewedByViewer(79L, OTHER, "mergeable"),
                mergeRequest(68L, OTHER, "conflict", true, 0, "2026-07-28T12:23:00Z")
        );

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.roles().authored()).isEqualTo(1);
        assertThat(result.roles().reviewing()).isEqualTo(1);
        assertThat(result.items()).hasSize(2);
    }

    @Test
    @DisplayName("내 차례 view_관여한 MR이 없음_모든 reason을 0으로 채워 반환한다")
    void myWork_noInvolvement_returnsEveryReasonAsZero() {
        givenOpenMergeRequests(mergeRequest(68L, OTHER, "conflict", true, 0, "2026-07-28T12:23:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).isEmpty();
        assertThat(result.actionableCount()).isZero();
        assertThat(result.countsByReason())
                .containsOnlyKeys(GitLabMyWorkReason.values())
                .containsValue(0);
        assertThat(result.openMergeRequestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("내 차례 view_draft인 내 MR_목록과 역할 건수에서 모두 제외한다")
    void myWork_draftMergeRequest_isExcluded() {
        givenOpenMergeRequests(draftOf(mergeRequest(80L, VIEWER, "conflict", true, 0, "2026-07-29T09:00:00Z")));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).isEmpty();
        assertThat(result.roles().authored()).isZero();
    }

    @Test
    @DisplayName("내 차례 view_여러 이유가 섞임_이유 우선순위 다음 오래 기다린 순으로 정렬한다")
    void myWork_multipleReasons_sortsByReasonThenOldestUpdated() {
        givenOpenMergeRequests(
                mergeRequest(79L, VIEWER, "unchecked", false, 0, "2026-07-29T09:00:00Z"),
                mergeRequest(53L, VIEWER, "mergeable", false, 1, "2026-07-28T14:00:00Z"),
                mergeRequest(78L, VIEWER, "conflict", true, 0, "2026-07-28T17:00:00Z"),
                mergeRequest(73L, VIEWER, "conflict", false, 0, "2026-07-27T16:00:00Z")
        );

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        // 충돌 2건이 먼저, 그 안에서는 updatedAt이 오래된 73이 앞. 판정 못 한 79가 마지막.
        assertThat(result.items()).extracting("iid").containsExactly(73L, 78L, 53L, 79L);
        assertThat(result.actionableCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("내 차례 view_GitLab 계정 미연결_빈 결과를 반환한다")
    void myWork_withoutGitLabAccount_returnsEmptyResult() {
        when(accountRepository.findByUserIdAndProvider(USER_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.empty());
        givenOpenMergeRequests(mergeRequest(73L, VIEWER, "conflict", false, 0, "2026-07-28T17:38:00Z"));

        GitLabMyWorkResponse result = service.myWork(USER_ID, WORKSPACE_ID);

        assertThat(result.items()).isEmpty();
        assertThat(result.roles().authored()).isZero();
        assertThat(result.roles().reviewing()).isZero();
    }

    private void givenOpenMergeRequests(GitLabMergeRequestRecord... records) {
        when(client.list(any(), anyLong(), eq("opened"), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        List.of(records), 1, 100, (long) records.length, 1, false));
    }

    private GitLabMergeRequestRecord mergeRequest(
            long iid,
            long authorId,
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
                user(authorId),
                "https://lab.ssafy.com/mr/" + iid,
                null,
                "feature/" + iid,
                "develop",
                List.of(user(authorId)),
                List.of(),
                false,
                userNotesCount,
                Instant.parse("2026-07-27T00:00:00Z"),
                Instant.parse(updatedAt),
                detailedMergeStatus,
                hasConflicts,
                "sha" + iid
        );
    }

    /** 남의 MR에 호출자가 리뷰어로 지정된 형태. 실측상 담당자는 작성자 본인이다. */
    private GitLabMergeRequestRecord reviewedByViewer(
            long iid,
            long authorId,
            String detailedMergeStatus
    ) {
        GitLabMergeRequestRecord base = mergeRequest(iid, authorId, detailedMergeStatus, false, 0,
                "2026-07-29T09:00:00Z");
        return new GitLabMergeRequestRecord(
                base.mergeRequestId(), base.iid(), base.title(), base.state(), base.author(),
                base.webUrl(), base.mergeStatus(), base.sourceBranch(), base.targetBranch(),
                base.assignees(), List.of(user(VIEWER)), base.draft(), base.userNotesCount(),
                base.createdAt(), base.updatedAt(), base.detailedMergeStatus(), base.hasConflicts(),
                base.sha()
        );
    }

    private GitLabMergeRequestRecord draftOf(GitLabMergeRequestRecord base) {
        return new GitLabMergeRequestRecord(
                base.mergeRequestId(), base.iid(), base.title(), base.state(), base.author(),
                base.webUrl(), base.mergeStatus(), base.sourceBranch(), base.targetBranch(),
                base.assignees(), base.reviewers(), true, base.userNotesCount(),
                base.createdAt(), base.updatedAt(), base.detailedMergeStatus(), base.hasConflicts(),
                base.sha()
        );
    }

    private GitLabUserRecord user(long id) {
        return new GitLabUserRecord(id, "user" + id, "사용자" + id, "https://avatar/" + id);
    }
}
