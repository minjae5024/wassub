package com.sixmen.backend.integration.gitlab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.gitlab.client.GitLabPageResult;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabMemberRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabUserRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabProjectEventPushDataRecord;
import com.sixmen.backend.integration.gitlab.client.GitLabProjectDashboardClient.GitLabProjectEventRecord;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityContributorResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityMemberResponse;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityResponse;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
class GitLabActivityViewServiceTest {

    private static final long USER_ID = 20L;
    private static final long WORKSPACE_ID = 10L;
    private static final long PROJECT_ID = 1373907L;
    /** 실측 계정. 30128=11kkh19, 29958=dutjddnr0916 */
    private static final long VIEWER = 30128L;
    private static final long OTHER = 29958L;
    /** 실측 봇. PAT를 발급할 때마다 생긴다. */
    private static final long BOT = 33275L;
    private static final String BOT_USERNAME = "project_1373907_bot_17fa8e1b32bc60dcd81106ab2e52adbe";

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    @Mock
    private WorkspaceGitLabContextService contextService;

    @Mock
    private GitLabProjectDashboardClient client;

    @Mock
    private UserToolAccountRepository accountRepository;

    @Mock
    private UserToolAccount viewerAccount;

    @InjectMocks
    private GitLabActivityViewService service;

    @BeforeEach
    void setUp() {
        when(contextService.resolve(USER_ID, WORKSPACE_ID))
                .thenReturn(new WorkspaceGitLabContext(PROJECT_ID, "gitlab-pat"));
        when(viewerAccount.getProviderUserId()).thenReturn(Long.toString(VIEWER));
        when(accountRepository.findByUserIdAndProvider(USER_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.of(viewerAccount));
        givenMembers();
        givenEvents();
    }

    @Test
    @DisplayName("활동 view_봇의 joined 이벤트_기여자 목록에서 제외한다")
    void activity_botEvent_isExcludedFromContributors() {
        // 실측(2026-07-29): 봇 joined 이벤트는 name만 ****로 가려지고 username은 그대로 온다.
        // 프로토타입은 username 존재 여부로 걸러서 이 봇이 기여자로 나타났다.
        givenEvents(
                event(BOT, BOT_USERNAME, "****", "joined", "2026-07-29T01:00:00Z", null),
                event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T02:00:00Z", 3)
        );

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.contributors())
                .extracting(GitLabActivityContributorResponse::username)
                .containsExactly("dutjddnr0916");
    }

    @Test
    @DisplayName("활동 view_봇 멤버_목록에서 빼고 botCount로만 알린다")
    void activity_botMembers_areCountedNotListed() {
        givenMembers(
                member(VIEWER, "11kkh19", "강기호", 40),
                member(BOT, BOT_USERNAME, "****", 40),
                member(BOT + 1, "project_1373907_bot_other", "****", 40)
        );

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.members())
                .extracting(GitLabActivityMemberResponse::username)
                .containsExactly("11kkh19");
        assertThat(result.botCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("활동 view_호출자 본인 멤버_viewer를 true로 표시한다")
    void activity_viewerMember_isMarkedByServer() {
        givenMembers(
                member(VIEWER, "11kkh19", "강기호", 40),
                member(OTHER, "dutjddnr0916", "여성욱", 30)
        );

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.members())
                .filteredOn(GitLabActivityMemberResponse::viewer)
                .extracting(GitLabActivityMemberResponse::username)
                .containsExactly("11kkh19");
    }

    @Test
    @DisplayName("활동 view_GitLab 계정이 없는 호출자_viewer가 전원 false다")
    void activity_viewerWithoutGitLabAccount_marksNobody() {
        when(accountRepository.findByUserIdAndProvider(USER_ID, ToolProvider.GITLAB))
                .thenReturn(Optional.empty());
        givenMembers(member(VIEWER, "11kkh19", "강기호", 40));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.members()).noneMatch(GitLabActivityMemberResponse::viewer);
    }

    @Test
    @DisplayName("활동 view_기여자 집계_이벤트 수 많은 순으로 정렬하고 커밋 수를 합산한다")
    void activity_contributors_areSortedByEventCountWithSummedCommits() {
        givenEvents(
                event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T02:00:00Z", 3),
                event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T03:00:00Z", 5),
                event(VIEWER, "11kkh19", "강기호", "pushed to", "2026-07-29T04:00:00Z", 1)
        );

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.contributors())
                .extracting(
                        GitLabActivityContributorResponse::username,
                        GitLabActivityContributorResponse::eventCount,
                        GitLabActivityContributorResponse::pushedCommitCount)
                .containsExactly(
                        tuple("dutjddnr0916", 2, 8),
                        tuple("11kkh19", 1, 1));
    }

    @Test
    @DisplayName("활동 view_멤버 활동량_이벤트 표본에 없으면 0으로 둔다")
    void activity_memberWithoutEvents_reportsZero() {
        givenMembers(
                member(VIEWER, "11kkh19", "강기호", 40),
                member(OTHER, "dutjddnr0916", "여성욱", 30)
        );
        givenEvents(event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T02:00:00Z", 3));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.members())
                .extracting(
                        GitLabActivityMemberResponse::username,
                        GitLabActivityMemberResponse::eventCount)
                .containsExactly(
                        tuple("11kkh19", 0),
                        tuple("dutjddnr0916", 1));
    }

    @Test
    @DisplayName("활동 view_일별 추이_활동이 없는 날도 0으로 채워 14일이 연속이다")
    void activity_dailyCounts_fillEmptyDaysWithinFourteenDays() {
        givenEvents();

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        LocalDate today = LocalDate.now(ZONE);
        assertThat(result.dailyCounts()).hasSize(14);
        assertThat(result.dailyCounts().get(0).date()).isEqualTo(today.minusDays(13));
        assertThat(result.dailyCounts().get(13).date()).isEqualTo(today);
        assertThat(result.dailyCounts()).allMatch(day -> day.count() == 0);
    }

    @Test
    @DisplayName("활동 view_오늘 발생한 이벤트_Asia/Seoul 기준 오늘 칸에 센다")
    void activity_todayEvent_isBucketedInSeoulTimezone() {
        // Why: GitLab이 주는 시각은 UTC다. UTC로 자르면 한국 시간 오전 9시 이전의 이벤트가
        // 전날 칸으로 밀린다.
        Instant now = Instant.now();
        givenEvents(event(OTHER, "dutjddnr0916", "여성욱", "pushed to", now.toString(), 1));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        LocalDate today = LocalDate.now(ZONE);
        assertThat(result.dailyCounts())
                .filteredOn(day -> day.date().equals(today))
                .singleElement()
                .satisfies(day -> assertThat(day.count()).isEqualTo(1));
    }

    @Test
    @DisplayName("활동 view_14일보다 오래된 이벤트_추이 집계에서 버린다")
    void activity_eventOutsideTrendWindow_isDropped() {
        givenEvents(event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2020-01-01T00:00:00Z", 1));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.dailyCounts()).allMatch(day -> day.count() == 0);
        // 표본 자체에는 남아 있어야 한다 — 기여자 집계는 구간과 무관하다.
        assertThat(result.sampleSize()).isEqualTo(1);
        assertThat(result.contributors()).hasSize(1);
    }

    @Test
    @DisplayName("활동 view_액션 분포_많은 순으로 정렬하고 actionName이 없으면 unknown으로 센다")
    void activity_byAction_sortsByCountAndFallsBackToUnknown() {
        givenEvents(
                event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T02:00:00Z", 1),
                event(OTHER, "dutjddnr0916", "여성욱", "pushed to", "2026-07-29T03:00:00Z", 1),
                event(VIEWER, "11kkh19", "강기호", null, "2026-07-29T04:00:00Z", null)
        );

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.byAction())
                .extracting(action -> action.action(), action -> action.count())
                .containsExactly(
                        tuple("pushed to", 2),
                        tuple("unknown", 1));
    }

    @Test
    @DisplayName("활동 view_표본 정보_sampleSize와 totalCount를 함께 내려준다")
    void activity_exposesSampleSizeAndTotalCount() {
        when(client.events(any(), anyLong(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        List.of(event(OTHER, "dutjddnr0916", "여성욱", "pushed to",
                                "2026-07-29T02:00:00Z", 1)),
                        1, 100, 530L, 6, true));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.sampleSize()).isEqualTo(1);
        assertThat(result.totalCount()).isEqualTo(530L);
    }

    @Test
    @DisplayName("활동 view_기여자 목록_최대 8명까지만 담는다")
    void activity_contributors_areCappedAtEight()  {
        GitLabProjectEventRecord[] events = new GitLabProjectEventRecord[10];
        for (int index = 0; index < 10; index++) {
            events[index] = event(
                    40000L + index, "user" + index, "사용자" + index, "pushed to",
                    "2026-07-29T02:00:00Z", 1);
        }
        givenEvents(events);

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.contributors()).hasSize(8);
    }

    @Test
    @DisplayName("활동 view_GitLab 호출_이벤트 1회와 멤버 1회만 부른다")
    void activity_callsGitLabOncePerResource() {
        service.activity(USER_ID, WORKSPACE_ID);

        verify(client).events(
                eq("gitlab-pat"), eq(PROJECT_ID), any(), any(), any(), any(), any(), eq(1), eq(100));
        verify(client).members(eq("gitlab-pat"), eq(PROJECT_ID), eq(1), eq(100));
        verifyNoMoreInteractions(client);
    }

    @Test
    @DisplayName("활동 view_권한 설명이 빈 문자열_null로 정리한다")
    void activity_blankAccessLevelDescription_becomesNull() {
        givenMembers(new GitLabMemberRecord(
                VIEWER, "11kkh19", "강기호", "https://avatar/1", 40, "   "));

        GitLabActivityResponse result = service.activity(USER_ID, WORKSPACE_ID);

        assertThat(result.members()).singleElement()
                .satisfies(member -> assertThat(member.accessLevelDescription()).isNull());
    }

    private void givenEvents(GitLabProjectEventRecord... events) {
        List<GitLabProjectEventRecord> content = List.of(events);
        when(client.events(any(), anyLong(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        content, 1, 100, (long) content.size(), 1, false));
    }

    private void givenMembers(GitLabMemberRecord... members) {
        List<GitLabMemberRecord> content = List.of(members);
        when(client.members(any(), anyLong(), anyInt(), anyInt()))
                .thenReturn(new GitLabPageResult<>(
                        content, 1, 100, (long) content.size(), 1, false));
    }

    private GitLabProjectEventRecord event(
            long userId,
            String username,
            String name,
            String actionName,
            String createdAt,
            Integer commitCount
    ) {
        return new GitLabProjectEventRecord(
                700_000L + userId,
                actionName,
                null,
                "Project",
                null,
                new GitLabUserRecord(userId, username, name, "https://avatar/" + userId),
                Instant.parse(createdAt),
                commitCount == null
                        ? null
                        : new GitLabProjectEventPushDataRecord(
                                commitCount, "pushed", "branch", null, null, "develop")
        );
    }

    private GitLabMemberRecord member(long userId, String username, String name, int accessLevel) {
        return new GitLabMemberRecord(
                userId, username, name, "https://avatar/" + userId, accessLevel, null);
    }
}
