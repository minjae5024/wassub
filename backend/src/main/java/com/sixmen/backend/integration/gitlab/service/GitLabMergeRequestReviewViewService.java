package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabDiscussionRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabNoteRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabCommitStatusRecord;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabCiStatusResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabDiscussionNoteResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMergeRequestReviewResponse;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MR 카드를 펼쳤을 때 필요한 리뷰 코멘트와 CI 상태를 조립한다.
 *
 * <p>GitLab 호출은 2회이고 서로 독립이라 동시에 던진다. {@code sha}를 호출자가 넘기기 때문에 MR 단건
 * 조회가 필요 없고, 따라서 순차 의존이 없다.
 *
 * <p>MR 메타데이터(제목·브랜치·작성자)는 반환하지 않는다 — 호출자가 {@code views/merge-requests}에서
 * 이미 받았다. 중복해서 내리면 두 응답이 어긋날 수 있다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabMergeRequestReviewViewService {

    /** 실측(2026-07-31) MR 53의 discussion은 9건이었다. 한 페이지로 전부 받는다. */
    private static final int PAGE_SIZE = 100;
    private static final int FIRST_PAGE = 1;

    private final WorkspaceGitLabContextService contextService;
    private final GitLabMergeRequestDashboardClient mergeRequestClient;
    private final GitLabRepositoryDashboardClient repositoryClient;

    /**
     * MR 하나의 리뷰 코멘트와 CI 상태를 반환한다.
     *
     * @param iid 프로젝트 내부 MR 번호
     * @param sha MR 최신 커밋 SHA. {@code views/merge-requests}가 내려준 값을 그대로 받는다
     */
    public GitLabMergeRequestReviewResponse review(Long userId, Long workspaceId, long iid, String sha) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);

        CompletableFuture<GitLabPageResult<GitLabDiscussionRecord>> discussions =
                CompletableFuture.supplyAsync(() ->
                        mergeRequestClient.discussions(context.accessToken(), context.projectId(),
                                iid, FIRST_PAGE, PAGE_SIZE));
        CompletableFuture<GitLabPageResult<GitLabCommitStatusRecord>> statuses =
                CompletableFuture.supplyAsync(() ->
                        repositoryClient.statuses(context.accessToken(), context.projectId(), sha,
                                null, null, null, null, null, FIRST_PAGE, PAGE_SIZE));

        GitLabPageResult<GitLabDiscussionRecord> discussionPage = join(discussions);
        GitLabPageResult<GitLabCommitStatusRecord> statusPage = join(statuses);

        return new GitLabMergeRequestReviewResponse(
                iid,
                sha,
                notes(discussionPage.content()),
                discussionPage.hasNext(),
                ciStatuses(statusPage.content())
        );
    }

    /**
     * Why: {@code join()}은 실패를 {@link CompletionException}으로 감싼다. 그대로 올리면
     * {@code GitLabDashboardApiException}의 상태 코드 매핑(403·404·429)이 무력화되고 500이 나간다.
     */
    private <T> T join(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw exception;
        }
    }

    /**
     * 사람이 남긴 코멘트만 시간순으로 평탄화한다.
     *
     * <p>Why: 시스템 노트를 반드시 걸른다. 실측(2026-07-31) MR 53의 discussion 9건 중 8건이
     * {@code assigned to @x}·{@code added 3 commits}·{@code approved this merge request} 같은 시스템
     * 노트였다. 걸르지 않으면 리뷰 코멘트 1건이 노이즈에 묻히고, 배지에 쓰는
     * {@code user_notes_count}(시스템 노트 제외 값)와 목록 길이가 어긋난다.
     *
     * <p>discussion 단위로 묶지 않는다 — 같은 실측에서 전부 {@code individual_note=true},
     * {@code resolvable=false}였다. 이 프로젝트는 인라인 diff 코멘트를 쓰지 않아 스레드가 없다.
     */
    private List<GitLabDiscussionNoteResponse> notes(List<GitLabDiscussionRecord> discussions) {
        return discussions.stream()
                .filter(discussion -> discussion.notes() != null)
                .flatMap(discussion -> discussion.notes().stream())
                .filter(note -> !Boolean.TRUE.equals(note.system()))
                .sorted(Comparator.comparing(
                        GitLabNoteRecord::createdAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(note -> new GitLabDiscussionNoteResponse(
                        note.noteId(),
                        user(note.author()),
                        note.body(),
                        note.createdAt(),
                        note.updatedAt()
                ))
                .toList();
    }

    /**
     * {@code name}별 최신 1건만 남긴다.
     *
     * <p>Why: 같은 잡을 재실행하면 GitLab이 레코드를 누적한다. 걸르지 않으면 화면에
     * {@code jenkins-build}가 success와 failed로 동시에 보여 어느 것이 현재인지 알 수 없다.
     * 최신 판정을 {@code finishedAt}이 아니라 {@code createdAt}으로 하는 이유는, 진행 중인 빌드의
     * {@code finishedAt}이 null이라 비교할 수 없기 때문이다 — 실측(2026-07-31) Jenkins는 완료 시점만
     * 올렸다.
     *
     * <p>대표 상태(하나라도 실패면 실패 등)를 서버가 만들지 않는다. 표시 정책이다.
     */
    private List<GitLabCiStatusResponse> ciStatuses(List<GitLabCommitStatusRecord> statuses) {
        Map<String, GitLabCommitStatusRecord> latestByName = new LinkedHashMap<>();
        for (GitLabCommitStatusRecord status : statuses) {
            latestByName.merge(status.name(), status, this::newer);
        }
        return latestByName.values().stream()
                .sorted(Comparator.comparing(
                        GitLabCommitStatusRecord::finishedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(status -> new GitLabCiStatusResponse(
                        status.name(),
                        status.status(),
                        status.targetUrl(),
                        status.description(),
                        status.finishedAt(),
                        status.allowFailure()
                ))
                .toList();
    }

    private GitLabCommitStatusRecord newer(GitLabCommitStatusRecord left, GitLabCommitStatusRecord right) {
        if (left.createdAt() == null) {
            return right;
        }
        if (right.createdAt() == null) {
            return left;
        }
        return left.createdAt().isAfter(right.createdAt()) ? left : right;
    }

    private GitLabUserResponse user(GitLabUserRecord record) {
        if (record == null) {
            return null;
        }
        return new GitLabUserResponse(record.userId(), record.username(), record.name(), record.avatarUrl());
    }
}
