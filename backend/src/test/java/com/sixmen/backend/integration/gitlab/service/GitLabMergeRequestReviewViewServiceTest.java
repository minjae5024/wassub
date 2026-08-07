package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabDiscussionRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabNoteRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabCommitStatusRecord;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabCiStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabDiscussionNoteResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMergeRequestReviewResponse;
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
class GitLabMergeRequestReviewViewServiceTest {

    private static final long USER_ID = 20L;
    private static final long WORKSPACE_ID = 10L;
    private static final long PROJECT_ID = 1373907L;
    private static final long IID = 53L;
    private static final String SHA = "8271b6322db4bda9c7268a779ca7a1451d7274bf";
    /** 실측 계정. 29958=dutjddnr0916, 30145=minjae5024 */
    private static final long AUTHOR = 29958L;
    private static final long REVIEWER = 30145L;

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabMergeRequestDashboardClient mergeRequestClient;

    @Mock
    private GitLabRepositoryDashboardClient repositoryClient;

    @InjectMocks
    private GitLabMergeRequestReviewViewService service;

    @BeforeEach
    void setUp() {
        when(contextService.resolve(USER_ID, WORKSPACE_ID))
                .thenReturn(new WorkspaceGitLabContext(PROJECT_ID, "gitlab-pat"));
        givenDiscussions();
        givenStatuses();
    }

    @Test
    @DisplayName("리뷰 상세 view_시스템 노트_전부 제외한다")
    void review_systemNotes_areFiltered() {
        // 실측(2026-07-31) MR 53: discussions 9건 중 system=false는 1건뿐이었다.
        // 필터를 빼면 리뷰 코멘트 1건이 노이즈 8건에 묻힌다.
        givenDiscussions(
                discussion(systemNote(2683474L, "requested review from @minjae5024", "2026-07-27T07:55:51Z")),
                discussion(humanNote(2686001L, "예외 처리 로직 추가 부탁드립니다", "2026-07-28T05:08:52Z")),
                discussion(systemNote(2686104L, "added 1 commit", "2026-07-28T05:23:01Z")),
                discussion(systemNote(2690958L, "approved this merge request", "2026-07-29T05:12:26Z"))
        );

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.discussions())
                .extracting(GitLabDiscussionNoteResponse::noteId)
                .containsExactly(2686001L);
    }

    @Test
    @DisplayName("리뷰 상세 view_사람 코멘트_작성자와 본문을 원문 그대로 담는다")
    void review_humanNote_carriesAuthorAndRawBody() {
        givenDiscussions(discussion(
                humanNote(2686001L, "현재 로직은 DB 트랜잭션 안에서\n\n* 항목", "2026-07-28T05:08:52Z")));

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        GitLabDiscussionNoteResponse note = result.discussions().get(0);
        assertThat(note.body()).isEqualTo("현재 로직은 DB 트랜잭션 안에서\n\n* 항목");
        assertThat(note.author().userId()).isEqualTo(REVIEWER);
        assertThat(note.author().name()).isEqualTo("사용자" + REVIEWER);
        assertThat(note.createdAt()).isEqualTo(Instant.parse("2026-07-28T05:08:52Z"));
    }

    @Test
    @DisplayName("리뷰 상세 view_노트 정렬_createdAt 오름차순으로 담는다")
    void review_notes_areOldestFirst() {
        givenDiscussions(
                discussion(humanNote(300L, "나중 코멘트", "2026-07-29T05:00:00Z")),
                discussion(humanNote(100L, "먼저 코멘트", "2026-07-27T05:00:00Z")),
                discussion(humanNote(200L, "중간 코멘트", "2026-07-28T05:00:00Z"))
        );

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.discussions())
                .extracting(GitLabDiscussionNoteResponse::noteId)
                .containsExactly(100L, 200L, 300L);
    }

    @Test
    @DisplayName("리뷰 상세 view_한 discussion에 노트 여러 건_평탄화해 담는다")
    void review_multipleNotesInOneDiscussion_areFlattened() {
        givenDiscussions(discussion(
                humanNote(100L, "첫 코멘트", "2026-07-27T05:00:00Z"),
                humanNote(200L, "답글", "2026-07-28T05:00:00Z")));

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.discussions())
                .extracting(GitLabDiscussionNoteResponse::noteId)
                .containsExactly(100L, 200L);
    }

    @Test
    @DisplayName("리뷰 상세 view_코멘트 없음_빈 배열을 담는다")
    void review_noNotes_returnsEmptyList() {
        givenDiscussions();

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.discussions()).isEmpty();
        assertThat(result.discussionsTruncated()).isFalse();
    }

    @Test
    @DisplayName("리뷰 상세 view_코멘트가 100건을 넘김_discussionsTruncated를 켠다")
    void review_moreThanOnePage_flagsTruncated() {
        // Why: 조용히 자르면 프론트가 전부 받은 줄 안다.
        when(mergeRequestClient.discussions(any(), anyLong(), anyLong(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        List.of(discussion(humanNote(100L, "코멘트", "2026-07-27T05:00:00Z"))),
                        1, 100, 150L, 2, true));

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.discussionsTruncated()).isTrue();
    }

    @Test
    @DisplayName("리뷰 상세 view_같은 name의 status 여러 건_createdAt 최신 1건만 남긴다")
    void review_duplicateStatusNames_keepOnlyLatest() {
        // Why: 같은 잡을 재실행하면 GitLab이 레코드를 누적한다. 안 걸르면 화면에
        // jenkins-build가 success와 failed로 동시에 보인다.
        givenStatuses(
                status("jenkins-build", "failed", "2026-07-24T05:00:00Z", "2026-07-24T05:01:00Z"),
                status("jenkins-build", "success", "2026-07-24T06:00:00Z", "2026-07-24T06:01:00Z"),
                status("jenkins-deploy", "success", "2026-07-24T07:00:00Z", "2026-07-24T07:01:00Z")
        );

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.ciStatuses())
                .extracting(GitLabCiStatusResponse::name, GitLabCiStatusResponse::status)
                .containsExactly(
                        tuple("jenkins-deploy", "success"),
                        tuple("jenkins-build", "success"));
    }

    @Test
    @DisplayName("리뷰 상세 view_finishedAt이 없는 status_뒤로 밀린다")
    void review_statusWithoutFinishedAt_sortsLast() {
        // 실측(2026-07-31) Jenkins는 완료 시점만 올린다. 진행 중 status는 finished_at이 없다.
        givenStatuses(
                status("jenkins-test", "running", "2026-07-24T08:00:00Z", null),
                status("jenkins-build", "success", "2026-07-24T06:00:00Z", "2026-07-24T06:01:00Z")
        );

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.ciStatuses())
                .extracting(GitLabCiStatusResponse::name)
                .containsExactly("jenkins-build", "jenkins-test");
    }

    @Test
    @DisplayName("리뷰 상세 view_CI status가 없는 SHA_빈 배열을 담는다")
    void review_noStatuses_returnsEmptyList() {
        givenStatuses();

        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.ciStatuses()).isEmpty();
    }

    @Test
    @DisplayName("리뷰 상세 view_iid와 sha_요청값을 그대로 되돌려준다")
    void review_echoesRequestKeys() {
        GitLabMergeRequestReviewResponse result = service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        assertThat(result.iid()).isEqualTo(IID);
        assertThat(result.sha()).isEqualTo(SHA);
    }

    @Test
    @DisplayName("리뷰 상세 view_GitLab 호출_discussions와 statuses를 각각 1회만 부른다")
    void review_callsEachGitLabApiOnce() {
        service.review(USER_ID, WORKSPACE_ID, IID, SHA);

        verify(mergeRequestClient).discussions("gitlab-pat", PROJECT_ID, IID, 1, 100);
        verify(repositoryClient).statuses(
                eq("gitlab-pat"), eq(PROJECT_ID), eq(SHA),
                any(), any(), any(), any(), any(), eq(1), eq(100));
        verify(contextService, times(1)).resolve(USER_ID, WORKSPACE_ID);
    }

    @Test
    @DisplayName("리뷰 상세 view_discussions가 429_CompletionException으로 감싸지 않고 전파한다")
    void review_rateLimited_propagatesDashboardApiException() {
        // Why: CompletableFuture.join()이 CompletionException으로 감싸면
        // GitLabDashboardApiException의 상태 코드 매핑(429)이 무력화되고 500이 나간다.
        when(mergeRequestClient.discussions(any(), anyLong(), anyLong(), anyInt(), anyInt()))
                .thenThrow(new GitLabDashboardApiException(GitLabDashboardApiException.Reason.RATE_LIMITED));

        assertThatThrownBy(() -> service.review(USER_ID, WORKSPACE_ID, IID, SHA))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason())
                                .isEqualTo(GitLabDashboardApiException.Reason.RATE_LIMITED));
    }

    @Test
    @DisplayName("리뷰 상세 view_statuses가 503_CompletionException으로 감싸지 않고 전파한다")
    void review_statusesUnavailable_propagatesDashboardApiException() {
        when(repositoryClient.statuses(any(), anyLong(), any(), any(), any(), any(), any(), any(),
                anyInt(), anyInt()))
                .thenThrow(new GitLabDashboardApiException(GitLabDashboardApiException.Reason.UNAVAILABLE));

        assertThatThrownBy(() -> service.review(USER_ID, WORKSPACE_ID, IID, SHA))
                .isInstanceOfSatisfying(GitLabDashboardApiException.class, exception ->
                        assertThat(exception.reason())
                                .isEqualTo(GitLabDashboardApiException.Reason.UNAVAILABLE));
    }

    private void givenDiscussions(GitLabDiscussionRecord... discussions) {
        List<GitLabDiscussionRecord> content = List.of(discussions);
        when(mergeRequestClient.discussions(any(), anyLong(), anyLong(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(content, 1, 100, (long) content.size(), 1, false));
    }

    private void givenStatuses(GitLabCommitStatusRecord... statuses) {
        List<GitLabCommitStatusRecord> content = List.of(statuses);
        when(repositoryClient.statuses(any(), anyLong(), any(), any(), any(), any(), any(), any(),
                anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(content, 1, 100, (long) content.size(), 1, false));
    }

    private GitLabDiscussionRecord discussion(GitLabNoteRecord... notes) {
        return new GitLabDiscussionRecord("discussion-" + notes[0].noteId(), List.of(notes));
    }

    private GitLabNoteRecord systemNote(long noteId, String body, String createdAt) {
        return new GitLabNoteRecord(noteId, body, true, user(AUTHOR),
                Instant.parse(createdAt), Instant.parse(createdAt));
    }

    private GitLabNoteRecord humanNote(long noteId, String body, String createdAt) {
        return new GitLabNoteRecord(noteId, body, false, user(REVIEWER),
                Instant.parse(createdAt), Instant.parse(createdAt));
    }

    private GitLabCommitStatusRecord status(String name, String status, String createdAt, String finishedAt) {
        return new GitLabCommitStatusRecord(
                407_675L,
                SHA,
                "feature/S15P11A502-77-notion-disconnect",
                status,
                name,
                "http://wassub.example.com:8080/job/project-be/135/display/redirect",
                status,
                Instant.parse(createdAt),
                null,
                finishedAt == null ? null : Instant.parse(finishedAt),
                false,
                null,
                null
        );
    }

    private GitLabUserRecord user(long id) {
        return new GitLabUserRecord(id, "user" + id, "사용자" + id, "https://avatar/" + id);
    }
}
