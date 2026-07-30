package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabProjectRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectSettingsClient.GitLabProjectSettingsRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabBranchCommitRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabBranchRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabRepositoryDashboardClient.GitLabProtectedBranchRecord;
import com.sixmen.backend.integration.gitlab.exception.GitLabDashboardApiException;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryBranchResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryViewResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckKey;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabSettingsCheckResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
class GitLabRepositoryViewServiceTest {

    private static final long USER_ID = 20L;
    private static final long WORKSPACE_ID = 10L;
    private static final long PROJECT_ID = 1373907L;

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabProjectDashboardClient projectClient;

    @Mock
    private GitLabRepositoryDashboardClient repositoryClient;

    @Mock
    private GitLabProjectSettingsClient settingsClient;

    @Mock
    private GitLabAccessTokenService accessTokenService;

    @InjectMocks
    private GitLabRepositoryViewService service;

    @BeforeEach
    void setUp() {
        when(contextService.resolve(USER_ID, WORKSPACE_ID))
                .thenReturn(new WorkspaceGitLabContext(PROJECT_ID, "gitlab-pat"));
        givenProject("private", false, "main");
        givenLanguages(Map.of("Java", 63.6, "TypeScript", 36.4));
        givenBranches(branch("main", true, true, false, daysAgo(1)));
        givenProtectedBranches(protectedBranch("main"));
        givenSettings("## 템플릿", true, true);
        givenAccessToken(true, daysAgo(-30));
    }

    @Test
    @DisplayName("저장소 view_MR 설정 조회 실패_settingsHealth만 null로 두고 나머지를 반환한다")
    void repository_settingsFailure_nullsOnlyThatBlock() {
        // Why: PAT 조회는 OWNER 전용이라 403이 난다. 화면 전체를 막지 않아야 한다.
        when(settingsClient.projectSettings(any(), anyLong()))
                .thenThrow(new GitLabDashboardApiException(GitLabDashboardApiException.Reason.FORBIDDEN));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.settingsHealth()).isNull();
        assertThat(result.project().name()).isEqualTo("S15P11A502");
        assertThat(result.repository().branchCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("저장소 view_PAT 상태 조회 실패_settingsHealth만 null로 둔다")
    void repository_accessTokenFailure_nullsOnlyThatBlock() {
        when(accessTokenService.getStatus(USER_ID, WORKSPACE_ID))
                .thenThrow(new GitLabDashboardApiException(GitLabDashboardApiException.Reason.FORBIDDEN));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.settingsHealth()).isNull();
        assertThat(result.repository()).isNotNull();
    }

    @Test
    @DisplayName("저장소 view_점검 항목_9개를 선언 순서대로 담는다")
    void repository_settingsHealth_containsEveryCheckInOrder() {
        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.settingsHealth())
                .extracting(GitLabSettingsCheckResponse::key)
                .containsExactly(GitLabSettingsCheckKey.values());
    }

    @Test
    @DisplayName("저장소 view_develop 브랜치가 없음_DEVELOP_BRANCH_PROTECTED를 통과로 둔다")
    void repository_withoutDevelopBranch_passesDevelopCheck() {
        // Why: 없음을 실패로 두면 고칠 수 없는 경고가 계속 남는다.
        givenBranches(branch("main", true, true, false, daysAgo(1)));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.DEVELOP_BRANCH_PROTECTED))
                .satisfies(found -> {
                    assertThat(found.ok()).isTrue();
                    assertThat(found.value()).isNull();
                });
    }

    @Test
    @DisplayName("저장소 view_develop이 보호되지 않음_DEVELOP_BRANCH_PROTECTED가 실패다")
    void repository_unprotectedDevelopBranch_failsDevelopCheck() {
        givenBranches(
                branch("main", true, true, false, daysAgo(1)),
                branch("develop", false, false, false, daysAgo(1))
        );

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.DEVELOP_BRANCH_PROTECTED).ok()).isFalse();
    }

    @Test
    @DisplayName("저장소 view_PAT 만료가 7일 이내_ACCESS_TOKEN_HEALTHY가 실패다")
    void repository_accessTokenExpiringSoon_failsCheck() {
        givenAccessToken(true, Instant.now().plus(3, ChronoUnit.DAYS));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.ACCESS_TOKEN_HEALTHY).ok()).isFalse();
    }

    @Test
    @DisplayName("저장소 view_PAT 만료 시각이 없음_활성 여부만 본다")
    void repository_accessTokenWithoutExpiry_checksActiveOnly() {
        // Why: 남은 일수를 0으로 취급하면 정상 토큰을 실패로 표시한다.
        givenAccessToken(true, null);

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.ACCESS_TOKEN_HEALTHY))
                .satisfies(found -> {
                    assertThat(found.ok()).isTrue();
                    assertThat(found.value()).isNull();
                });
    }

    @Test
    @DisplayName("저장소 view_MR 템플릿이 공백뿐_MR_TEMPLATE이 실패다")
    void repository_blankMergeRequestTemplate_failsCheck() {
        givenSettings("   ", true, true);

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.MR_TEMPLATE))
                .satisfies(found -> {
                    assertThat(found.ok()).isFalse();
                    assertThat(found.value()).isNull();
                });
    }

    @Test
    @DisplayName("저장소 view_설정 boolean이 null_실패로 판정한다")
    void repository_nullSettingBooleans_failChecks() {
        // Why: lab.ssafy.com이 이 boolean들을 null로 보낼 수 있다.
        when(settingsClient.projectSettings(any(), anyLong())).thenReturn(
                new GitLabProjectSettingsRecord(
                        PROJECT_ID, "main", "https://lab.ssafy.com/p", "merge", "default_off",
                        "## 템플릿", null, null, null));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.DISCUSSIONS_MUST_RESOLVE).ok()).isFalse();
        assertThat(check(result, GitLabSettingsCheckKey.REMOVE_SOURCE_BRANCH).ok()).isFalse();
    }

    @Test
    @DisplayName("저장소 view_마지막 커밋이 14일 초과_stale로 표시하고 센다")
    void repository_oldBranch_isMarkedStale() {
        givenBranches(
                branch("main", true, true, false, daysAgo(1)),
                branch("feature/old", false, false, false, daysAgo(20))
        );

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().staleBranchCount()).isEqualTo(1);
        assertThat(result.repository().branches())
                .filteredOn(GitLabRepositoryBranchResponse::stale)
                .extracting(GitLabRepositoryBranchResponse::name)
                .containsExactly("feature/old");
    }

    @Test
    @DisplayName("저장소 view_커밋 시각이 없는 브랜치_stale로 단정하지 않는다")
    void repository_branchWithoutCommitDate_isNotStale() {
        givenBranches(branch("feature/no-commit", false, false, false, null));

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().staleBranchCount()).isZero();
        assertThat(result.repository().branches()).singleElement()
                .satisfies(found -> {
                    assertThat(found.stale()).isFalse();
                    assertThat(found.lastCommitAt()).isNull();
                });
    }

    @Test
    @DisplayName("저장소 view_브랜치 목록_보호·기본·이름 순으로 정렬한다")
    void repository_branches_areSortedByProtectionThenDefaultThenName() {
        givenBranches(
                branch("zeta", false, false, false, daysAgo(1)),
                branch("alpha", false, false, false, daysAgo(1)),
                branch("main", true, true, false, daysAgo(1)),
                branch("develop", true, false, false, daysAgo(1))
        );

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().branches())
                .extracting(GitLabRepositoryBranchResponse::name)
                .containsExactly("main", "develop", "alpha", "zeta");
    }

    @Test
    @DisplayName("저장소 view_브랜치 집계_보호·머지 건수를 센다")
    void repository_countsProtectedAndMergedBranches() {
        givenBranches(
                branch("main", true, true, false, daysAgo(1)),
                branch("develop", true, false, false, daysAgo(1)),
                branch("feature/done", false, false, true, daysAgo(1))
        );

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().branchCount()).isEqualTo(3);
        assertThat(result.repository().protectedBranchCount()).isEqualTo(2);
        assertThat(result.repository().mergedBranchCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("저장소 view_언어 비율_큰 순으로 정렬하고 반올림하지 않는다")
    void repository_languages_areSortedWithoutRounding() {
        Map<String, Double> languages = new LinkedHashMap<>();
        languages.put("TypeScript", 36.4);
        languages.put("Java", 63.6);
        givenLanguages(languages);

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().languages())
                .extracting(language -> language.name(), language -> language.percentage())
                .containsExactly(tuple("Java", 63.6), tuple("TypeScript", 36.4));
    }

    @Test
    @DisplayName("저장소 view_언어를 감지하지 못함_빈 배열을 반환한다")
    void repository_noLanguages_returnsEmptyList() {
        givenLanguages(null);

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(result.repository().languages()).isEmpty();
    }

    @Test
    @DisplayName("저장소 view_공개 저장소이고 아카이브됨_두 점검이 실패다")
    void repository_publicAndArchivedProject_failsChecks() {
        givenProject("public", true, "main");

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.PRIVATE_VISIBILITY))
                .satisfies(found -> {
                    assertThat(found.ok()).isFalse();
                    assertThat(found.value()).isEqualTo("public");
                });
        assertThat(check(result, GitLabSettingsCheckKey.NOT_ARCHIVED).ok()).isFalse();
    }

    @Test
    @DisplayName("저장소 view_보호 브랜치 규칙이 없음_PROTECTED_BRANCH_RULES가 실패다")
    void repository_withoutProtectedBranchRules_failsCheck() {
        givenProtectedBranches();

        GitLabRepositoryViewResponse result = service.repository(USER_ID, WORKSPACE_ID);

        assertThat(check(result, GitLabSettingsCheckKey.PROTECTED_BRANCH_RULES))
                .satisfies(found -> {
                    assertThat(found.ok()).isFalse();
                    assertThat(found.value()).isNull();
                });
    }

    private GitLabSettingsCheckResponse check(
            GitLabRepositoryViewResponse response,
            GitLabSettingsCheckKey key
    ) {
        return response.settingsHealth().stream()
                .filter(found -> found.key() == key)
                .findFirst()
                .orElseThrow();
    }

    private Instant daysAgo(int days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    private void givenProject(String visibility, boolean archived, String defaultBranch) {
        when(projectClient.project(any(), anyLong())).thenReturn(new GitLabProjectRecord(
                PROJECT_ID,
                "S15P11A502",
                "s15-webmobile1-sub1/S15P11A502",
                "설명",
                defaultBranch,
                visibility,
                archived,
                Instant.parse("2026-07-29T00:00:00Z"),
                "https://lab.ssafy.com/s15-webmobile1-sub1/S15P11A502"
        ));
    }

    private void givenLanguages(Map<String, Double> languages) {
        when(projectClient.languages(any(), anyLong())).thenReturn(languages);
    }

    private void givenBranches(GitLabBranchRecord... branches) {
        List<GitLabBranchRecord> content = List.of(branches);
        when(repositoryClient.branches(any(), anyLong(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        content, 1, 100, (long) content.size(), 1, false));
    }

    private void givenProtectedBranches(GitLabProtectedBranchRecord... rules) {
        when(repositoryClient.protectedBranches(any(), anyLong(), any())).thenReturn(List.of(rules));
    }

    private void givenSettings(
            String template,
            boolean discussionsMustResolve,
            boolean removeSourceBranch
    ) {
        when(settingsClient.projectSettings(any(), anyLong())).thenReturn(
                new GitLabProjectSettingsRecord(
                        PROJECT_ID, "main", "https://lab.ssafy.com/p", "merge", "default_off",
                        template, removeSourceBranch, false, discussionsMustResolve));
    }

    private void givenAccessToken(boolean active, Instant expiresAt) {
        when(accessTokenService.getStatus(USER_ID, WORKSPACE_ID))
                .thenReturn(new GitLabAccessTokenResponse(77L, expiresAt, active));
    }

    private GitLabBranchRecord branch(
            String name,
            boolean protectedBranch,
            boolean defaultBranch,
            boolean merged,
            Instant lastCommitAt
    ) {
        return new GitLabBranchRecord(
                name,
                lastCommitAt == null
                        ? null
                        : new GitLabBranchCommitRecord("sha", "sho", "커밋", "작성자", lastCommitAt),
                merged,
                protectedBranch,
                false,
                false,
                true,
                defaultBranch,
                "https://lab.ssafy.com/tree/" + name
        );
    }

    private GitLabProtectedBranchRecord protectedBranch(String name) {
        return new GitLabProtectedBranchRecord(name, List.of(), List.of(), false, null, false);
    }
}
