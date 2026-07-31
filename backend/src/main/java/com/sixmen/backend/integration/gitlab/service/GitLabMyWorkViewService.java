package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabMergeRequestRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabMergeRequestDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkItemResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkReason;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkRoleCountsResponse;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 차례 화면을 조립한다. GitLab 호출은 열린 MR 목록 1회뿐이고 판정·정렬을 서버에서 마친다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabMyWorkViewService {

    /** 열린 MR은 실측 최대 5건이라 한 페이지로 전부 받는다. */
    private static final int MERGE_REQUEST_PAGE_SIZE = 100;

    private static final String STATE_OPENED = "opened";
    private static final String STATUS_CONFLICT = "conflict";
    private static final String STATUS_MERGEABLE = "mergeable";

    private final WorkspaceGitLabContextService contextService;
    private final GitLabMergeRequestDashboardClient client;
    private final UserToolAccountRepository accountRepository;

    /**
     * 호출자와 관련된 열린 Merge Request를 이유별로 분류해 반환한다.
     */
    public GitLabMyWorkResponse myWork(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);
        Long viewerId = viewerGitLabUserId(userId);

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

        List<GitLabMyWorkItemResponse> items = selectMyWork(page.content(), viewerId);

        return new GitLabMyWorkResponse(
                countActionable(items),
                countByRole(page.content(), viewerId),
                countByReason(items),
                items,
                page.content().size(),
                page.totalElements(),
                page.hasNext()
        );
    }

    /**
     * Why: 대시보드는 워크스페이스 공용 PAT(봇)로 GitLab을 부른다(ADR-0007). GitLab에
     * {@code /user}를 물으면 봇이 답하고 {@code scope=assigned_to_me} 같은 파라미터도 봇 기준이라
     * 쓸 수 없다. 그래서 "요청한 사람이 GitLab에서 누구인지"는 로그인 때 저장한 DB 값에서 읽는다.
     *
     * <p>GitLab 계정이 없으면 null이다. 이 경우 "내 것"을 가릴 수 없어 빈 결과가 된다.
     */
    private Long viewerGitLabUserId(Long userId) {
        return accountRepository.findByUserIdAndProvider(userId, ToolProvider.GITLAB)
                .map(UserToolAccount::getProviderUserId)
                .map(Long::parseLong)
                .orElse(null);
    }

    /**
     * 열린 MR 중 호출자와 관련된 것만 골라 이유를 붙이고 정렬한다.
     *
     * <p>draft는 제외한다 — 작성자가 준비 중이라고 표시한 상태이므로 재촉 대상이 아니고 대표 숫자만
     * 부풀린다.
     */
    private List<GitLabMyWorkItemResponse> selectMyWork(
            List<GitLabMergeRequestRecord> mergeRequests,
            Long viewerId
    ) {
        if (viewerId == null) {
            return List.of();
        }

        List<GitLabMyWorkItemResponse> items = new ArrayList<>();
        for (GitLabMergeRequestRecord mergeRequest : mergeRequests) {
            if (Boolean.TRUE.equals(mergeRequest.draft())) {
                continue;
            }
            if (isAuthor(mergeRequest, viewerId)) {
                items.add(toItem(mergeRequest, reasonForMyMergeRequest(mergeRequest)));
                continue;
            }
            // Why: 리뷰를 요청받은 MR에는 머지 상태를 따로 보지 않는다. 어느 쪽이든 내 행동은
            // "리뷰하러 간다"로 같다.
            if (isAssignedToMe(mergeRequest, viewerId)) {
                items.add(toItem(mergeRequest, GitLabMyWorkReason.REVIEW_REQUESTED));
            }
        }

        items.sort(Comparator
                .comparingInt((GitLabMyWorkItemResponse item) -> item.reason().ordinal())
                .thenComparing(GitLabMyWorkItemResponse::updatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())));
        return List.copyOf(items);
    }

    /**
     * 내가 작성자인 MR을 막고 있는 이유를 고른다. 충돌이면 다른 무엇보다 먼저 리베이스해야 한다.
     *
     * <p>Why: 충돌 판정에 {@code has_conflicts}를 쓰지 않는다. 이 필드는 {@code merge_status}가
     * 정확히 {@code cannot_be_merged}일 때만 true라서(실측 2026-07-29, 열린 MR 4건 4/4), 대상 브랜치가
     * 움직인 뒤의 {@code cannot_be_merged_recheck}·{@code checking} 구간에서 실제로 충돌인 MR을
     * false로 보고한다. {@code detailed_merge_status}는 그 구간에도 마지막 판정을 유지한다.
     */
    private GitLabMyWorkReason reasonForMyMergeRequest(GitLabMergeRequestRecord mergeRequest) {
        if (STATUS_CONFLICT.equals(mergeRequest.detailedMergeStatus())) {
            return GitLabMyWorkReason.CONFLICT;
        }
        if (userNotesCount(mergeRequest) > 0) {
            return GitLabMyWorkReason.REPLY_NEEDED;
        }
        if (STATUS_MERGEABLE.equals(mergeRequest.detailedMergeStatus())) {
            return GitLabMyWorkReason.READY_TO_MERGE;
        }
        // Why: 여기서 항목을 버리면 unchecked·checking 상태의 MR이 화면에서 조용히 사라진다.
        // 우리가 규칙을 두지 않은 상태값도 남겨서 존재를 알 수 있게 한다.
        return GitLabMyWorkReason.IN_PROGRESS;
    }

    /**
     * 역할별 관여 건수. {@code selectMyWork}과 같은 필터를 쓰되 행동이 필요한지와 무관하게 센다.
     * 그래야 "내가 올린 MR 3건인데 처리할 것 0건"이 드러난다.
     */
    private GitLabMyWorkRoleCountsResponse countByRole(
            List<GitLabMergeRequestRecord> mergeRequests,
            Long viewerId
    ) {
        if (viewerId == null) {
            return new GitLabMyWorkRoleCountsResponse(0, 0);
        }

        int authored = 0;
        int reviewing = 0;
        for (GitLabMergeRequestRecord mergeRequest : mergeRequests) {
            if (Boolean.TRUE.equals(mergeRequest.draft())) {
                continue;
            }
            if (isAuthor(mergeRequest, viewerId)) {
                authored++;
            } else if (isAssignedToMe(mergeRequest, viewerId)) {
                reviewing++;
            }
        }
        return new GitLabMyWorkRoleCountsResponse(authored, reviewing);
    }

    /** 0인 이유도 모두 담는다 — 클라이언트가 "정말 0인지"를 보여줄 수 있어야 한다. */
    private Map<GitLabMyWorkReason, Integer> countByReason(List<GitLabMyWorkItemResponse> items) {
        Map<GitLabMyWorkReason, Integer> counts = new EnumMap<>(GitLabMyWorkReason.class);
        for (GitLabMyWorkReason reason : GitLabMyWorkReason.values()) {
            counts.put(reason, 0);
        }
        for (GitLabMyWorkItemResponse item : items) {
            counts.merge(item.reason(), 1, Integer::sum);
        }
        return counts;
    }

    private int countActionable(List<GitLabMyWorkItemResponse> items) {
        return (int) items.stream()
                .filter(item -> item.reason() != GitLabMyWorkReason.IN_PROGRESS)
                .count();
    }

    private boolean isAuthor(GitLabMergeRequestRecord mergeRequest, Long viewerId) {
        return mergeRequest.author() != null && viewerId.equals(mergeRequest.author().userId());
    }

    private boolean isAssignedToMe(GitLabMergeRequestRecord mergeRequest, Long viewerId) {
        return containsUser(mergeRequest.reviewers(), viewerId)
                || containsUser(mergeRequest.assignees(), viewerId);
    }

    private boolean containsUser(List<GitLabUserRecord> users, Long viewerId) {
        return users != null && users.stream()
                .anyMatch(user -> user != null && viewerId.equals(user.userId()));
    }

    private GitLabMyWorkItemResponse toItem(
            GitLabMergeRequestRecord mergeRequest,
            GitLabMyWorkReason reason
    ) {
        return new GitLabMyWorkItemResponse(
                reason,
                mergeRequest.iid(),
                mergeRequest.title(),
                mergeRequest.webUrl(),
                mergeRequest.sourceBranch(),
                mergeRequest.targetBranch(),
                toUserResponse(mergeRequest.author()),
                toUserResponses(mergeRequest.reviewers()),
                userNotesCount(mergeRequest),
                mergeRequest.detailedMergeStatus(),
                mergeRequest.createdAt(),
                mergeRequest.updatedAt()
        );
    }

    private int userNotesCount(GitLabMergeRequestRecord mergeRequest) {
        return mergeRequest.userNotesCount() == null ? 0 : mergeRequest.userNotesCount();
    }

    private List<GitLabUserResponse> toUserResponses(List<GitLabUserRecord> users) {
        if (users == null) {
            return List.of();
        }
        return users.stream().map(this::toUserResponse).toList();
    }

    private GitLabUserResponse toUserResponse(GitLabUserRecord user) {
        if (user == null) {
            return null;
        }
        return new GitLabUserResponse(user.userId(), user.username(), user.name(), user.avatarUrl());
    }
}
