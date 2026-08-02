package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowItemResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowResponse;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팀 리뷰 흐름 화면을 조립한다. GitLab 호출은 열린 MR 목록 1회뿐이다.
 *
 * <p>Why: 판정 근거를 {@link GitLabMyWorkViewService}와 같은 필드로 맞춘다. 같은 MR 목록을 두 화면이
 * 다르게 해석하면 "내 차례 1건"과 "충돌 0건"이 동시에 보이는 일이 생긴다. 실제로 프론트에서
 * 그런 어긋남이 있었다 — 종합 현황이 상수 필드({@code blocking_discussions_resolved})를 근거로 삼아
 * 지표가 항상 0이었다.
 *
 * <p>호출자 신원을 읽지 않는다 — 이 화면은 팀 전체 지표이고 "내 것"을 가리지 않는다.
 * 개인 지표는 {@code views/my-work}가 담당한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabTeamFlowViewService {

    /** 열린 MR은 실측 최대 5건이라 한 페이지로 전부 받는다. */
    private static final int MERGE_REQUEST_PAGE_SIZE = 100;

    private static final String STATE_OPENED = "opened";
    private static final String STATUS_CONFLICT = "conflict";
    private static final String STATUS_MERGEABLE = "mergeable";

    private final WorkspaceGitLabContextService contextService;
    private final GitLabMergeRequestDashboardClient client;

    /**
     * 열린 Merge Request 전체의 상태 분포를 반환한다.
     */
    public GitLabTeamFlowResponse teamFlow(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);

        GitLabPageResult<GitLabMergeRequestRecord> page = client.list(
                context.accessToken(),
                context.projectId(),
                STATE_OPENED,
                null,
                null,
                null,
                1,
                MERGE_REQUEST_PAGE_SIZE
        );

        List<GitLabMergeRequestRecord> open = page.content();
        List<GitLabMergeRequestRecord> active = open.stream()
                .filter(mergeRequest -> !isDraft(mergeRequest))
                .toList();

        int mergeableCount = (int) active.stream().filter(this::isMergeable).count();

        return new GitLabTeamFlowResponse(
                open.size(),
                open.size() - active.size(),
                (int) active.stream().filter(this::isConflicted).count(),
                (int) active.stream().filter(this::isCommented).count(),
                mergeableCount,
                (int) active.stream().filter(this::hasReviewer).count(),
                mergeReadyPercentage(mergeableCount, active.size()),
                items(active),
                page.totalElements(),
                page.hasNext()
        );
    }

    /**
     * Why: 활성 MR이 0건이면 0을 반환한다. 0으로 나누는 것을 막는 것도 있지만, 이때 100%를 보여주면
     * "전부 머지 가능"으로 읽혀 실제로는 아무것도 없다는 사실이 가려진다.
     */
    private int mergeReadyPercentage(int mergeableCount, int activeCount) {
        if (activeCount == 0) {
            return 0;
        }
        return Math.round((float) mergeableCount * 100 / activeCount);
    }

    /**
     * 오래 열려 있는 활성 MR을 앞에 둔다. {@code createdAt}이 없으면 정렬 기준이 없어 뒤로 밀린다.
     *
     * <p>Why: {@code updatedAt}이 아니라 {@code createdAt}으로 정렬한다. {@code updatedAt}은 라벨
     * 변경·리베이스·승인 같은 시스템 이벤트로도 갱신되므로 3주째 머지되지 않은 MR이 방금 갱신된 것처럼
     * 보인다. {@code createdAt}은 불변이라 재조회해도 순서가 튀지 않는다.
     *
     * <p>"정체"를 서버가 판정하지 않는다 — 며칠부터 정체인지는 표시 정책이고, 경과 시간을 굳혀 보내면
     * 화면을 열어둔 채로 시간이 지나도 값이 갱신되지 않는다.
     */
    private List<GitLabTeamFlowItemResponse> items(List<GitLabMergeRequestRecord> active) {
        return active.stream()
                .sorted(Comparator.comparing(
                        GitLabMergeRequestRecord::createdAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(mergeRequest -> new GitLabTeamFlowItemResponse(
                        mergeRequest.iid(),
                        mergeRequest.title(),
                        mergeRequest.webUrl(),
                        mergeRequest.sourceBranch(),
                        mergeRequest.targetBranch(),
                        user(mergeRequest.author()),
                        users(mergeRequest.reviewers()),
                        mergeRequest.userNotesCount() == null ? 0 : mergeRequest.userNotesCount(),
                        mergeRequest.detailedMergeStatus(),
                        mergeRequest.sha(),
                        mergeRequest.createdAt(),
                        mergeRequest.updatedAt()
                ))
                .toList();
    }

    private List<GitLabUserResponse> users(List<GitLabUserRecord> records) {
        if (records == null) {
            return List.of();
        }
        return records.stream().map(this::user).toList();
    }

    private GitLabUserResponse user(GitLabUserRecord record) {
        if (record == null) {
            return null;
        }
        return new GitLabUserResponse(record.userId(), record.username(), record.name(), record.avatarUrl());
    }

    private boolean isDraft(GitLabMergeRequestRecord mergeRequest) {
        return Boolean.TRUE.equals(mergeRequest.draft());
    }

    /**
     * Why: {@code has_conflicts}를 쓰지 않는다. 이 필드는 {@code merge_status}가 정확히
     * {@code cannot_be_merged}일 때만 true라서(실측 2026-07-29, 열린 MR 4건 4/4), 대상 브랜치가 움직인
     * 뒤의 {@code cannot_be_merged_recheck}·{@code checking} 구간에서 실제로 충돌인 MR을 false로
     * 보고한다. {@code detailed_merge_status}는 그 구간에도 마지막 판정을 유지한다.
     */
    private boolean isConflicted(GitLabMergeRequestRecord mergeRequest) {
        return STATUS_CONFLICT.equals(mergeRequest.detailedMergeStatus());
    }

    /**
     * Why: {@code blocking_discussions_resolved}를 쓰지 않는다. 이 프로젝트는 인라인 diff 코멘트를 쓰지
     * 않아 resolvable 스레드가 없고, 실측(2026-07-29) MR 73건 전부 true인 상수였다.
     */
    private boolean isCommented(GitLabMergeRequestRecord mergeRequest) {
        return mergeRequest.userNotesCount() != null && mergeRequest.userNotesCount() > 0;
    }

    private boolean isMergeable(GitLabMergeRequestRecord mergeRequest) {
        return STATUS_MERGEABLE.equals(mergeRequest.detailedMergeStatus());
    }

    private boolean hasReviewer(GitLabMergeRequestRecord mergeRequest) {
        return mergeRequest.reviewers() != null && !mergeRequest.reviewers().isEmpty();
    }
}
