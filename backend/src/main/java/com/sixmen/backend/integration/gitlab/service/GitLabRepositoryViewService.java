package com.sixmen.backend.integration.gitlab.service;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabProjectRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient.GitLabProjectSettingsRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabBranchRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabProtectedBranchRecord;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryLanguageResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryProjectResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryStatsResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryViewResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckKey;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 저장소·설정점검 화면을 조립한다. GitLab 호출은 프로젝트·언어·브랜치·보호브랜치·설정·PAT 6회다.
 *
 * <p>세 블록을 함께 담는 이유: 설정 점검이 프로젝트({@code visibility}·{@code archived})와
 * 브랜치(기본·develop 보호 여부)를 판정 근거로 쓴다. 나누면 같은 데이터를 두 번 부른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GitLabRepositoryViewService {

    /** 브랜치는 실측 11개라 한 페이지로 전부 받는다. */
    private static final int BRANCH_PAGE_SIZE = 100;

    /** 마지막 커밋이 이 일수보다 오래된 브랜치를 정리 후보로 본다. */
    private static final int STALE_DAYS = 14;

    /** PAT 만료가 이 일수 이내면 경고한다. */
    private static final int PAT_WARNING_DAYS = 7;

    private static final String DEVELOP_BRANCH = "develop";
    private static final String VISIBILITY_PRIVATE = "private";

    private final WorkspaceGitLabContextService contextService;
    private final GitLabProjectDashboardClient projectClient;
    private final GitLabRepositoryDashboardClient repositoryClient;
    private final GitLabProjectSettingsClient settingsClient;
    private final GitLabAccessTokenService accessTokenService;

    /**
     * 저장소 상태와 설정 점검 결과를 반환한다.
     */
    public GitLabRepositoryViewResponse repository(Long userId, Long workspaceId) {
        WorkspaceGitLabContext context = contextService.resolve(userId, workspaceId);

        GitLabProjectRecord project = projectClient.project(context.accessToken(), context.projectId());
        Map<String, Double> languages = projectClient.languages(context.accessToken(), context.projectId());
        GitLabPageResult<GitLabBranchRecord> branches = repositoryClient.branches(
                context.accessToken(), context.projectId(), null, null, null, 1, BRANCH_PAGE_SIZE);
        List<GitLabProtectedBranchRecord> protectedBranches = repositoryClient.protectedBranches(
                context.accessToken(), context.projectId(), null);

        Instant now = Instant.now();

        return new GitLabRepositoryViewResponse(
                toProject(project),
                toStats(branches, languages, now),
                settingsHealth(userId, workspaceId, context, project, branches.content(), protectedBranches, now)
        );
    }

    private GitLabRepositoryProjectResponse toProject(GitLabProjectRecord project) {
        return new GitLabRepositoryProjectResponse(
                project.projectId(),
                project.name(),
                project.pathWithNamespace(),
                project.description(),
                project.defaultBranch(),
                project.visibility(),
                project.archived(),
                project.lastActivityAt(),
                project.webUrl()
        );
    }

    /**
     * 브랜치·언어 집계.
     *
     * <p>브랜치가 기준 브랜치보다 몇 커밋 뒤처졌는지는 계산하지 않는다. GitLab {@code /commits}는
     * {@code X-Total}을 주지 않고 {@code /repository/compare}는 응답에 전체 diff 본문을 담아(실측 수백 KB)
     * 개수를 세는 용도로 쓸 수 없다. 마지막 커밋 시각으로 대체하면 오래전에 갈라진 브랜치에 최근 커밋
     * 하나를 더한 경우 "최신"으로 보이므로 틀린 숫자가 된다 — 보여주지 않는 편이 낫다.
     */
    private GitLabRepositoryStatsResponse toStats(
            GitLabPageResult<GitLabBranchRecord> branches,
            Map<String, Double> languages,
            Instant now
    ) {
        List<GitLabRepositoryBranchResponse> items = branches.content().stream()
                .map(branch -> toBranch(branch, now))
                .sorted(Comparator
                        .comparing(GitLabRepositoryBranchResponse::protectedBranch).reversed()
                        .thenComparing(Comparator
                                .comparing(GitLabRepositoryBranchResponse::defaultBranch).reversed())
                        .thenComparing(GitLabRepositoryBranchResponse::name,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        return new GitLabRepositoryStatsResponse(
                items.size(),
                (int) items.stream().filter(GitLabRepositoryBranchResponse::protectedBranch).count(),
                (int) items.stream().filter(GitLabRepositoryBranchResponse::merged).count(),
                (int) items.stream().filter(GitLabRepositoryBranchResponse::stale).count(),
                items,
                toLanguages(languages),
                branches.hasNext()
        );
    }

    private GitLabRepositoryBranchResponse toBranch(GitLabBranchRecord branch, Instant now) {
        Instant lastCommitAt = branch.commit() == null ? null : branch.commit().createdAt();
        return new GitLabRepositoryBranchResponse(
                branch.name(),
                branch.protectedBranch(),
                branch.defaultBranch(),
                branch.merged(),
                branch.developersCanPush(),
                branch.developersCanMerge(),
                lastCommitAt,
                isStale(lastCommitAt, now),
                branch.webUrl()
        );
    }

    /** Why: 커밋 시각을 모르면 false다 — 모르는 것을 "방치"로 단정하지 않는다. */
    private boolean isStale(Instant lastCommitAt, Instant now) {
        return lastCommitAt != null
                && Duration.between(lastCommitAt, now).toDays() > STALE_DAYS;
    }

    /** Why: GitLab이 준 비율을 반올림하지 않는다. 합이 100이 아닐 수 있고 그대로 보여주는 게 정직하다. */
    private List<GitLabRepositoryLanguageResponse> toLanguages(Map<String, Double> languages) {
        if (languages == null) {
            return List.of();
        }
        return languages.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(entry -> new GitLabRepositoryLanguageResponse(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * 설정 점검. 각 항목을 {@code (key, ok, value)}로만 내리고 한국어 문구는 클라이언트가 매핑한다.
     *
     * <p>Why: MR 설정과 PAT 상태는 권한에 따라 실패할 수 있다(PAT 조회는 OWNER 전용이라 403). 그때
     * 블록 전체를 null로 두고 나머지(프로젝트·브랜치)를 반환해 화면 전체를 막지 않는다. 원인을 삼키면
     * 진단이 불가능하므로 로그에는 남긴다.
     */
    private List<GitLabSettingsCheckResponse> settingsHealth(
            Long userId,
            Long workspaceId,
            WorkspaceGitLabContext context,
            GitLabProjectRecord project,
            List<GitLabBranchRecord> branches,
            List<GitLabProtectedBranchRecord> protectedBranches,
            Instant now
    ) {
        GitLabProjectSettingsRecord settings;
        GitLabAccessTokenResponse accessToken;
        try {
            settings = settingsClient.projectSettings(context.accessToken(), context.projectId());
            accessToken = accessTokenService.getStatus(userId, workspaceId);
        } catch (GitLabDashboardApiException exception) {
            log.warn("설정 점검을 조회하지 못해 블록을 비운다. workspaceId={}, reason={}",
                    workspaceId, exception.reason());
            return null;
        }

        GitLabBranchRecord defaultBranch = findBranch(branches, GitLabBranchRecord::defaultBranch);
        GitLabBranchRecord developBranch = findBranch(branches,
                branch -> DEVELOP_BRANCH.equals(branch.name()));

        List<GitLabSettingsCheckResponse> checks = new ArrayList<>();
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.DEFAULT_BRANCH_PROTECTED,
                defaultBranch != null && defaultBranch.protectedBranch(),
                defaultBranch == null ? null : defaultBranch.name()));
        // Why: develop이 없으면 통과로 본다. 이 팀의 브랜치 전략이 아닐 수 있어 없음을 실패로 두면
        // 고칠 수 없는 경고가 계속 남는다.
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.DEVELOP_BRANCH_PROTECTED,
                developBranch == null || developBranch.protectedBranch(),
                developBranch == null ? null : developBranch.name()));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.PROTECTED_BRANCH_RULES,
                !protectedBranches.isEmpty(),
                protectedBranches.isEmpty() ? null : String.valueOf(protectedBranches.size())));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.PRIVATE_VISIBILITY,
                VISIBILITY_PRIVATE.equals(project.visibility()),
                project.visibility()));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.NOT_ARCHIVED,
                !project.archived(),
                Boolean.toString(project.archived())));
        checks.add(accessTokenCheck(accessToken, now));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.MR_TEMPLATE,
                hasText(settings.mergeRequestsTemplate()),
                hasText(settings.mergeRequestsTemplate())
                        ? String.valueOf(settings.mergeRequestsTemplate().length())
                        : null));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.DISCUSSIONS_MUST_RESOLVE,
                Boolean.TRUE.equals(settings.onlyAllowMergeIfAllDiscussionsAreResolved()),
                null));
        checks.add(new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.REMOVE_SOURCE_BRANCH,
                Boolean.TRUE.equals(settings.removeSourceBranchAfterMerge()),
                null));
        return List.copyOf(checks);
    }

    /**
     * PAT는 활성이고 만료가 {@value #PAT_WARNING_DAYS}일 넘게 남아야 통과다.
     *
     * <p>Why: 만료 시각이 없으면 활성 여부만 본다. 만료가 없는 토큰은 실측에서 관측되지 않았지만
     * GitLab이 null을 줄 수 있고, 그때 남은 일수를 0으로 취급하면 정상 토큰을 실패로 표시한다.
     */
    private GitLabSettingsCheckResponse accessTokenCheck(
            GitLabAccessTokenResponse accessToken,
            Instant now
    ) {
        if (accessToken.expiresAt() == null) {
            return new GitLabSettingsCheckResponse(
                    GitLabSettingsCheckKey.ACCESS_TOKEN_HEALTHY, accessToken.active(), null);
        }
        long remainingDays = Duration.between(now, accessToken.expiresAt()).toDays();
        return new GitLabSettingsCheckResponse(
                GitLabSettingsCheckKey.ACCESS_TOKEN_HEALTHY,
                accessToken.active() && remainingDays > PAT_WARNING_DAYS,
                String.valueOf(remainingDays));
    }

    private GitLabBranchRecord findBranch(
            List<GitLabBranchRecord> branches,
            java.util.function.Predicate<GitLabBranchRecord> predicate
    ) {
        return branches.stream().filter(predicate).findFirst().orElse(null);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
