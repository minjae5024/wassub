package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.ai.buildlog.service.BuildLogAnalysisJobService;
import com.sixmen.backend.ai.review.domain.AiReviewJob;
import com.sixmen.backend.ai.review.domain.AiReviewJobStatus;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Action;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Author;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Branch;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Cause;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeItem;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.ChangeSet;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild.Revision;
import com.sixmen.backend.integration.jenkins.client.JenkinsBuild;
import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsJobInjection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse.TriggerType;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildHistoryResponse.Build;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildHistoryResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse.BuildBadge;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse.Job;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsBuildStatusRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JenkinsBuildHistoryServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WORKSPACE_ID = 1L;
    private static final String JENKINS_URL = "https://jenkins-1.ssafy.com";
    private static final String USERNAME = "admin";
    private static final String DUMMY_API_KEY = "dummy-jenkins-api-key";
    private static final String JOB_NAME = "team/be-ci";
    private static final String MR_CAUSE = "Triggered by GitLab Merge Request #129: "
            + "s15-webmobile1-sub1/bugfix/S15P11A502-186-sse-fix => develop";

    @Mock
    private JenkinsConnectionRepository connectionRepository;

    @Mock
    private JenkinsJobInjectionRepository injectionRepository;

    @Mock
    private JenkinsBuildStatusRepository buildStatusRepository;

    @Mock
    private JenkinsClient jenkinsClient;

    @Mock
    private OAuthTokenCipher cipher;

    @Mock
    private WorkspaceToolContextService toolContextService;

    @Mock
    private BuildLogAnalysisJobService analysisJobService;

    @InjectMocks
    private JenkinsBuildHistoryService service;

    // ── 주입된 job 목록 (1단) ──────────────────────────────────────────────────

    @DisplayName("주입한 job을 기준으로 최근 빌드 결과를 붙여 돌려준다")
    @Test
    void jobStatuses_injectedJobs_joinsLatestBuildResult() {
        // given
        when(injectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(List.of(injection("team/be-ci"), injection("team/fe-ci")));
        when(buildStatusRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(List.of(status("team/be-ci", 12, "SUCCESS")));

        // when
        JenkinsJobStatusResponse response = service.jobStatuses(USER_ID, WORKSPACE_ID);

        // then — 한 번도 빌드하지 않은 job은 저장 행이 없어 NONE이다
        assertThat(response.jobs())
                .extracting(Job::name, Job::status)
                .containsExactly(
                        tuple("team/be-ci", BuildBadge.SUCCESS),
                        tuple("team/fe-ci", BuildBadge.NONE));
    }

    @DisplayName("UNSTABLE과 ABORTED는 FAILURE로 묶고 NOT_BUILT는 NONE으로 준다")
    @Test
    void jobStatuses_variousJenkinsResults_normalizesToThreeBadges() {
        // given
        when(injectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(
                injection("a"), injection("b"), injection("c"), injection("d"), injection("e")));
        when(buildStatusRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(
                status("a", 1, "FAILURE"), status("b", 1, "UNSTABLE"), status("c", 1, "ABORTED"),
                status("d", 1, "NOT_BUILT"), status("e", 1, "SOMETHING_NEW")));

        // when
        JenkinsJobStatusResponse response = service.jobStatuses(USER_ID, WORKSPACE_ID);

        // then — 모르는 값을 FAILURE에 넣지 않는다. 실패한 적 없는 job을 🔴로 만들 수 없다
        assertThat(response.jobs())
                .extracting(Job::name, Job::status)
                .containsExactly(
                        tuple("a", BuildBadge.FAILURE),
                        tuple("b", BuildBadge.FAILURE),
                        tuple("c", BuildBadge.FAILURE),
                        tuple("d", BuildBadge.NONE),
                        tuple("e", BuildBadge.NONE));
    }

    @DisplayName("주입한 job이 없으면 빈 목록을 준다")
    @Test
    void jobStatuses_withoutInjection_returnsEmptyList() {
        // given — 연동이 없는 워크스페이스도 이 경로로 온다. Jenkins를 부르지 않는다
        when(injectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of());
        when(buildStatusRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of());

        // when
        JenkinsJobStatusResponse response = service.jobStatuses(USER_ID, WORKSPACE_ID);

        // then
        assertThat(response.jobs()).isEmpty();
        verify(connectionRepository, never()).findByWorkspaceId(any());
    }

    @DisplayName("멤버가 아니면 job 목록을 조회할 수 없다")
    @Test
    void jobStatuses_notMember_throwsToolContextException() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.jobStatuses(USER_ID, WORKSPACE_ID))
                .isInstanceOf(ToolContextException.class);
        verify(injectionRepository, never()).findByWorkspaceId(any());
    }

    // ── 최근 빌드 이력 (2단) ───────────────────────────────────────────────────

    @DisplayName("최근 빌드를 최신순으로 돌려주고 진행 중인 빌드는 result를 비운다")
    @Test
    void recentBuilds_runningBuildInHistory_returnsNullResultWithBuildingFlag() {
        // given — 방금 누른 빌드가 목록에 보여야 한다. 수동 빌드 API는 빌드 번호를 주지 않는다
        givenConnection();
        givenRecentBuilds(
                running(9, "sha-9"),
                completed(8, "FAILURE", "sha-8", change("aaa111", "김민우")));

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.jobName()).isEqualTo(JOB_NAME);
        assertThat(response.builds())
                .extracting(Build::buildNumber, Build::result, Build::building, Build::commitAuthor)
                .containsExactly(
                        tuple(9, null, true, null),
                        tuple(8, "FAILURE", false, "김민우"));
    }

    @DisplayName("변경집합이 빈 빌드는 SHA1이 같은 직전 빌드에서 커밋 작성자를 채운다")
    @Test
    void recentBuilds_buildWithEmptyChangeSet_fillsAuthorFromPreviousBuild() {
        // given — 같은 커밋을 두 번 빌드하면 번호가 큰 쪽의 변경집합이 빈다(실측)
        givenConnection();
        givenRecentBuilds(
                completed(184, "SUCCESS", "9197c605"),
                completed(183, "SUCCESS", "9197c605", change("ea3235e1", "minjae5024")));

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.builds())
                .extracting(Build::buildNumber, Build::commitAuthor)
                .containsExactly(tuple(184, "minjae5024"), tuple(183, "minjae5024"));
    }

    @DisplayName("같은 커밋을 여러 번 재빌드해도 커밋 정보를 이어서 따라간다")
    @Test
    void recentBuilds_repeatedRebuildsOfSameCommit_walksBackUntilChangeSetFound() {
        // given — #4·#3이 비어 있고 #2에만 변경집합이 있다. 한 칸만 보면 #4가 #3(빈 것)에서
        // 멈춰 계속 공백이 된다
        givenConnection();
        givenRecentBuilds(
                completed(4, "SUCCESS", "7624d207"),
                completed(3, "SUCCESS", "7624d207"),
                completed(2, "SUCCESS", "7624d207", change("7624d207", "developersmminwoo")),
                completed(1, "SUCCESS", "628d49d0", change("628d49d0", "minjae5024")));

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.builds())
                .extracting(Build::buildNumber, Build::commitAuthor)
                .containsExactly(
                        tuple(4, "developersmminwoo"),
                        tuple(3, "developersmminwoo"),
                        tuple(2, "developersmminwoo"),
                        tuple(1, "minjae5024"));
    }

    @DisplayName("따라가는 중에 SHA1이 끊기면 거기서 멈춘다")
    @Test
    void recentBuilds_revisionChangesWhileWalking_stopsAtBoundary() {
        // given — #3은 다른 커밋이므로 #2까지 따라가면 거짓이 된다
        givenConnection();
        givenRecentBuilds(
                completed(4, "SUCCESS", "7624d207"),
                completed(3, "SUCCESS", "aaaa1111"),
                completed(2, "SUCCESS", "aaaa1111", change("aaaa1111", "minjae5024")));

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then — #4는 비고, #3은 SHA1이 같은 #2에서 채워진다
        assertThat(response.builds())
                .extracting(Build::buildNumber, Build::commitAuthor)
                .containsExactly(
                        tuple(4, null),
                        tuple(3, "minjae5024"),
                        tuple(2, "minjae5024"));
    }

    @DisplayName("상세도 같은 커밋의 재빌드를 이어서 따라간다")
    @Test
    void buildDetail_repeatedRebuilds_walksPreviousBuildsUntilChangeSetFound() {
        // given — #4 → #3(빈 것) → #2(커밋 있음). 왕복이 두 번 일어난다
        givenConnection();
        givenBuild(emptyChangeSetBuild(4, "7624d207"));
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 4))
                .thenReturn(emptyChangeSetBuild(3, "7624d207"));
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 3))
                .thenReturn(completed(2, "SUCCESS", "7624d207", change("7624d207", "developersmminwoo")));

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 4);

        // then
        assertThat(response.commitHash()).isEqualTo("7624d207");
        assertThat(response.commitAuthor()).isEqualTo("developersmminwoo");
    }

    @DisplayName("가장 오래된 빌드의 변경집합이 비면 직전 빌드가 조회 범위 밖이라 작성자가 없다")
    @Test
    void recentBuilds_oldestBuildWithEmptyChangeSet_leavesAuthorNull() {
        // given
        givenConnection();
        givenRecentBuilds(completed(180, "SUCCESS", "sha-180", change("bbb222", "brightrain453")),
                completed(179, "SUCCESS", "sha-179"));

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.builds())
                .extracting(Build::buildNumber, Build::commitAuthor)
                .containsExactly(tuple(180, "brightrain453"), tuple(179, null));
    }

    @DisplayName("빌드 이력이 없으면 빈 목록을 주고 빌드 상태를 저장하지 않는다")
    @Test
    void recentBuilds_jobWithoutBuilds_returnsEmptyListWithoutSaving() {
        // given
        givenConnection();
        givenRecentBuilds();

        // when
        JenkinsBuildHistoryResponse response = service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.builds()).isEmpty();
        verify(buildStatusRepository, never()).save(any());
    }

    @DisplayName("Jenkins에 없는 job이면 404를 그대로 전달한다")
    @Test
    void recentBuilds_jobNotFoundInJenkins_propagatesNotFound() {
        // given — Jenkins에서 직접 삭제된 job이 드롭다운에 남아 있을 때의 경로다
        givenConnection();
        when(jenkinsClient.fetchRecentBuilds(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME))
                .thenThrow(JenkinsApiException.jobNotFound(JOB_NAME));

        // when & then
        assertThatThrownBy(() -> service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining(JOB_NAME);
    }

    @DisplayName("Jenkins 연동이 없으면 404로 거절한다")
    @Test
    void recentBuilds_withoutConnection_throwsNotFound() {
        // given
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("Jenkins 연동이 없습니다");
    }

    @DisplayName("멤버가 아니면 이력을 조회할 수 없다")
    @Test
    void recentBuilds_notMember_throwsToolContextException() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME))
                .isInstanceOf(ToolContextException.class);
        verify(jenkinsClient, never())
                .fetchRecentBuilds(anyString(), anyString(), anyString(), anyString());
    }

    // ── 저장된 빌드 상태 자기 치유 ─────────────────────────────────────────────

    @DisplayName("저장 행이 없으면 이력의 최신 결과로 새로 만든다")
    @Test
    void recentBuilds_withoutStoredStatus_savesLatestResult() {
        // given — 웹훅을 한 번도 못 받은 job이다
        givenConnection();
        givenRecentBuilds(completed(12, "SUCCESS", "sha-12"));
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, JOB_NAME))
                .thenReturn(Optional.empty());

        // when
        service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        verify(buildStatusRepository).save(any(JenkinsBuildStatus.class));
    }

    @DisplayName("저장 행이 낡았으면 이력의 최신 결과로 갱신한다")
    @Test
    void recentBuilds_staleStoredStatus_updatesToLatestResult() {
        // given — 웹훅이 유실되면 저장 행이 Jenkins보다 뒤처진다
        givenConnection();
        givenRecentBuilds(completed(12, "SUCCESS", "sha-12"));
        JenkinsBuildStatus stored = status(JOB_NAME, 9, "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, JOB_NAME))
                .thenReturn(Optional.of(stored));

        // when
        service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(stored.getBuildNumber()).isEqualTo(12);
        assertThat(stored.getBuildStatus()).isEqualTo("SUCCESS");
    }

    @DisplayName("저장된 번호보다 크지 않으면 갱신하지 않는다")
    @Test
    void recentBuilds_storedStatusNotOlder_keepsStoredValue() {
        // given — 역행 가드는 웹훅 경로와 같다(ADR-0014 결정 4)
        givenConnection();
        givenRecentBuilds(completed(12, "SUCCESS", "sha-12"));
        JenkinsBuildStatus stored = status(JOB_NAME, 12, "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, JOB_NAME))
                .thenReturn(Optional.of(stored));

        // when
        service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(stored.getBuildStatus()).isEqualTo("FAILURE");
    }

    @DisplayName("최신 빌드가 진행 중이면 결과가 확정된 그다음 빌드로 갱신한다")
    @Test
    void recentBuilds_latestBuildStillRunning_usesNewestCompletedBuild() {
        // given — 진행 중인 빌드는 result가 없어 저장할 값이 없다
        givenConnection();
        givenRecentBuilds(running(13, "sha-13"), completed(12, "SUCCESS", "sha-12"));
        JenkinsBuildStatus stored = status(JOB_NAME, 9, "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, JOB_NAME))
                .thenReturn(Optional.of(stored));

        // when
        service.recentBuilds(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(stored.getBuildNumber()).isEqualTo(12);
    }

    // ── 빌드 상세 (3단) ────────────────────────────────────────────────────────

    @DisplayName("분석을 요청하지 않은 빌드의 aiAnalysis는 null이다")
    @Test
    void buildDetail_analysisNeverRequested_leavesAiAnalysisNull() {
        // given
        givenConnection();
        givenBuild(detail(12, "FAILURE", "Started by user admin",
                "hudson.model.Cause$UserIdCause", "origin/main", change("abc1234def", "hong")));
        when(analysisJobService.findLatest(WORKSPACE_ID, JOB_NAME, 12)).thenReturn(Optional.empty());

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 12);

        // then — "아직 안 눌렀다"와 "분석 중"을 같은 값으로 표현하지 않는다
        assertThat(response.aiAnalysis()).isNull();
    }

    @DisplayName("분석 결과가 있으면 aiAnalysis에 markdown과 data를 담아 준다")
    @Test
    void buildDetail_analysisResultReceived_fillsAiAnalysis() {
        // given
        givenConnection();
        givenBuild(detail(12, "FAILURE", "Started by user admin",
                "hudson.model.Cause$UserIdCause", "origin/main", change("abc1234def", "hong")));
        AiReviewJob job = AiReviewJob.create("job-jk-12", BuildLogAnalysisJobService.JOB_TYPE,
                WORKSPACE_ID, Map.of("jobName", JOB_NAME, "buildNumber", 12));
        // AI가 준 키는 snake_case다. 가공하지 않고 그대로 넘기는지 확인한다
        job.applyResult(null, null, Map.of(
                "markdown", "## 🚨 Jenkins 빌드 실패 원인 분석",
                "data", Map.of("summary", "NPE", "failing_file", "UserService.java:L42")));
        when(analysisJobService.findLatest(WORKSPACE_ID, JOB_NAME, 12)).thenReturn(Optional.of(job));

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 12);

        // then
        assertThat(response.aiAnalysis().status()).isEqualTo(AiReviewJobStatus.RESULT_RECEIVED);
        assertThat(response.aiAnalysis().markdown()).isEqualTo("## 🚨 Jenkins 빌드 실패 원인 분석");
        assertThat(response.aiAnalysis().data())
                .containsEntry("failing_file", "UserService.java:L42");
    }

    @DisplayName("MR로 인한 빌드는 원인 문장에서 소스·타겟 브랜치를 뽑는다")
    @Test
    void buildDetail_mergeRequestBuild_parsesSourceAndTargetBranch() {
        // given — 구조화된 필드가 없어 shortDescription을 깬다
        givenConnection();
        givenBuild(detail(183, "SUCCESS", MR_CAUSE,
                "com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause",
                "origin/develop", change("0a8b67c3", "minjae5024")));

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 183);

        // then — 소스 브랜치의 접두사는 떼지 않는다. 그룹명인지 소스 프로젝트 경로인지 미확인이다
        assertThat(response.sourceBranch()).isEqualTo("s15-webmobile1-sub1/bugfix/S15P11A502-186-sse-fix");
        assertThat(response.targetBranch()).isEqualTo("develop");
        assertThat(response.triggerType()).isEqualTo(TriggerType.WEBHOOK);
    }

    @DisplayName("푸시로 인한 빌드는 빌드된 브랜치에서 origin 접두사를 떼 타겟 브랜치로 준다")
    @Test
    void buildDetail_pushBuild_stripsRemotePrefixFromBranch() {
        // given
        givenConnection();
        givenBuild(detail(12, "SUCCESS", "Started by user 김민우",
                "hudson.model.Cause$UserIdCause", "origin/develop", change("aaa111", "김민우")));

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 12);

        // then
        assertThat(response.sourceBranch()).isNull();
        assertThat(response.targetBranch()).isEqualTo("develop");
        assertThat(response.triggerType()).isEqualTo(TriggerType.USER);
    }

    @DisplayName("멀티브랜치 인덱싱이 건 빌드는 SYSTEM으로 준다")
    @Test
    void buildDetail_branchIndexingCause_mapsToSystemTriggerType() {
        // given — 로컬 Jenkins 2.541.3 실측으로 확인한 클래스명이다
        givenConnection();
        givenBuild(detail(6, "SUCCESS", "Branch indexing",
                "jenkins.branch.BranchIndexingCause", null, null));

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 6);

        // then — 멀티브랜치는 BuildData를 쓰지 않아 브랜치를 모른다
        assertThat(response.triggerType()).isEqualTo(TriggerType.SYSTEM);
        assertThat(response.targetBranch()).isNull();
    }

    @DisplayName("브랜치 이름의 refs/remotes/origin 접두사도 떼어낸다")
    @Test
    void buildDetail_refsRemotesBranchName_stripsFullPrefix() {
        // given — branch specifier로 지정한 job은 refs/remotes/origin/main 형태로 온다(실측).
        // GitLab 웹훅 빌드의 origin/develop 과 형태가 다르다
        givenConnection();
        givenBuild(detail(2, "SUCCESS", "Started by user 김민우",
                "hudson.model.Cause$UserIdCause", "refs/remotes/origin/main", null));
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 2))
                .thenReturn(null);

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 2);

        // then
        assertThat(response.targetBranch()).isEqualTo("main");
    }

    @DisplayName("우리가 확인하지 않은 원인은 OTHER로 준다")
    @Test
    void buildDetail_unknownCause_mapsToOtherTriggerType() {
        // given — SCM 폴링·업스트림 트리거는 클래스를 실측하지 않았다
        givenConnection();
        givenBuild(detail(7, "SUCCESS", "Started by an SCM change",
                "hudson.triggers.SCMTrigger$SCMTriggerCause", "origin/develop", null));

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 7);

        // then
        assertThat(response.triggerType()).isEqualTo(TriggerType.OTHER);
    }

    @DisplayName("커밋 정보와 소요 시간, 로그 URL을 함께 준다")
    @Test
    void buildDetail_completedBuild_returnsCommitAndLogUrl() {
        // given
        givenConnection();
        givenBuild(detail(183, "SUCCESS", MR_CAUSE,
                "com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause",
                "origin/develop", change("0a8b67c3", "minjae5024")));

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 183);

        // then — Jenkins가 준 절대 URL의 호스트는 버리고 우리가 저장한 주소에 붙인다(ADR-0014 결정 7)
        assertThat(response.commitHash()).isEqualTo("0a8b67c3");
        assertThat(response.commitMessage()).isEqualTo("메시지");
        assertThat(response.commitAuthor()).isEqualTo("minjae5024");
        assertThat(response.durationMs()).isEqualTo(621L);
        assertThat(response.timestamp()).isEqualTo(Instant.ofEpochMilli(1785822834389L));
        assertThat(response.logUrl())
                .isEqualTo(JENKINS_URL + "/job/team/job/be-ci/183/console");
    }

    @DisplayName("로그 URL은 인코딩된 경로를 디코딩하지 않고 저장된 주소에 붙인다")
    @Test
    void buildDetail_encodedJobPath_keepsPercentEscapesInLogUrl() {
        // given — 로컬 Jenkins 실측 url. 폴더 이름의 공백·중괄호와 멀티브랜치 이중 인코딩이 실려 온다
        givenConnection();
        JenkinsBuild build = new JenkinsBuild(6, "SUCCESS", false, 1785822834389L, 496L,
                "http://localhost:8088/job/fold%20er~%7B%7D/job/in+ner/job/pipe-probe/6/",
                List.of(new Action(null, null)), null, null);
        givenBuild(build);
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 6))
                .thenReturn(null);

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 6);

        // then — 디코딩하면 공백·중괄호가 날것으로 남아 링크가 깨진다
        assertThat(response.logUrl()).isEqualTo(
                JENKINS_URL + "/job/fold%20er~%7B%7D/job/in+ner/job/pipe-probe/6/console");
    }

    @DisplayName("진행 중인 빌드는 소요 시간을 비운다")
    @Test
    void buildDetail_runningBuild_leavesDurationNull() {
        // given — Jenkins는 진행 중인 빌드의 duration을 0으로 준다
        givenConnection();
        JenkinsBuild build = new JenkinsBuild(13, null, true, 1785822834389L, 0L,
                "http://localhost:8088/job/team/job/be-ci/13/",
                List.of(new Action(null, null)), null, null);
        givenBuild(build);

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 13);

        // then
        assertThat(response.result()).isNull();
        assertThat(response.building()).isTrue();
        assertThat(response.durationMs()).isNull();
    }

    @DisplayName("변경집합이 빈 빌드는 직전 빌드를 따로 조회해 커밋 정보를 채운다")
    @Test
    void buildDetail_emptyChangeSet_fetchesPreviousBuildToFillCommit() {
        // given — previousBuild는 tree 필드로 받을 수 없어(실측) 별도 왕복으로 가져온다
        givenConnection();
        givenBuild(emptyChangeSetBuild(184, "9197c605"));
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 184))
                .thenReturn(completed(183, "SUCCESS", "9197c605", change("ea3235e1", "minjae5024")));

        // when
        JenkinsBuildDetailResponse response =
                service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 184);

        // then
        assertThat(response.commitHash()).isEqualTo("ea3235e1");
        assertThat(response.commitAuthor()).isEqualTo("minjae5024");
    }

    @DisplayName("직전 빌드가 없으면 커밋 정보를 비운다")
    @Test
    void buildDetail_withoutPreviousBuild_leavesCommitNull() {
        // given — 첫 빌드거나 오래된 빌드가 정리된 경우 Jenkins가 404를 준다(실측). 실패가 아니다
        givenConnection();
        givenBuild(emptyChangeSetBuild(1, "9197c605"));
        when(jenkinsClient.fetchPreviousBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 1))
                .thenReturn(null);

        // when
        JenkinsBuildDetailResponse response = service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 1);

        // then
        assertThat(response.commitHash()).isNull();
        assertThat(response.commitMessage()).isNull();
        assertThat(response.commitAuthor()).isNull();
    }

    @DisplayName("변경집합이 있으면 직전 빌드를 조회하지 않는다")
    @Test
    void buildDetail_changeSetPresent_doesNotFetchPreviousBuild() {
        // given — 왕복을 아낀다. 비지 않은 빌드에서는 보완이 필요 없다
        givenConnection();
        givenBuild(detail(183, "SUCCESS", MR_CAUSE,
                "com.dabsquared.gitlabjenkins.cause.GitLabWebHookCause",
                "origin/develop", change("0a8b67c3", "minjae5024")));

        // when
        service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 183);

        // then
        verify(jenkinsClient, never())
                .fetchPreviousBuild(anyString(), anyString(), anyString(), anyString(), anyInt());
    }

    @DisplayName("없는 빌드 번호면 404를 그대로 전달한다")
    @Test
    void buildDetail_buildNotFound_propagatesNotFound() {
        // given — Build Discarder가 오래된 빌드를 지우면 번호가 사라진다
        givenConnection();
        when(jenkinsClient.fetchBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, 3))
                .thenThrow(JenkinsApiException.buildNotFound(JOB_NAME, 3));

        // when & then
        assertThatThrownBy(() -> service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 3))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("#3");
    }

    @DisplayName("멤버가 아니면 빌드 상세를 조회할 수 없다")
    @Test
    void buildDetail_notMember_throwsToolContextException() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.buildDetail(USER_ID, WORKSPACE_ID, JOB_NAME, 183))
                .isInstanceOf(ToolContextException.class);
        verify(jenkinsClient, never())
                .fetchBuild(anyString(), anyString(), anyString(), anyString(), anyInt());
    }

    // ── 픽스처 ────────────────────────────────────────────────────────────────

    private JenkinsConnection connection() {
        return JenkinsConnection.builder()
                .workspaceId(WORKSPACE_ID)
                .jenkinsUrl(JENKINS_URL)
                .jenkinsUsername(USERNAME)
                .encryptedApiKey("encrypted-key")
                .webhookSecret("encrypted-secret")
                .jenkinsCredentialId("ssafy-dashboard-1")
                .build();
    }

    private void givenConnection() {
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        when(cipher.decrypt("encrypted-key")).thenReturn(DUMMY_API_KEY);
    }

    private void givenRecentBuilds(JenkinsBuild... builds) {
        when(jenkinsClient.fetchRecentBuilds(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME))
                .thenReturn(List.of(builds));
    }

    private void givenBuild(JenkinsBuild build) {
        when(jenkinsClient.fetchBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, build.number()))
                .thenReturn(build);
    }

    private JenkinsJobInjection injection(String jobFullName) {
        return JenkinsJobInjection.builder()
                .workspaceId(WORKSPACE_ID)
                .jobFullName(jobFullName)
                .itemType("PIPELINE")
                .build();
    }

    private JenkinsBuildStatus status(String jobFullName, int buildNumber, String buildStatus) {
        return new JenkinsBuildStatus(WORKSPACE_ID, jobFullName, buildNumber, buildStatus);
    }

    private ChangeItem change(String commitId, String author) {
        return new ChangeItem(commitId, "메시지", 1_000L, new Author(author));
    }

    /** 상세 조회 응답 중 변경집합만 빈 빌드. Jenkins는 빈 배열로도 {@code null}로도 준다(실측). */
    private JenkinsBuild emptyChangeSetBuild(int number, String sha1) {
        return new JenkinsBuild(number, "SUCCESS", false, 1785822834389L, 500L,
                "http://localhost:8088/job/team/job/be-ci/" + number + "/",
                List.of(new Action(null, new Revision(List.of(new Branch(sha1, "origin/develop"))))),
                null, null);
    }

    /** 이력 목록 tree 질의가 돌려주는 형태 — duration·url·causes가 없다. */
    private JenkinsBuild completed(int number, String result, String sha1, ChangeItem... changes) {
        return new JenkinsBuild(number, result, false, 1785822834389L, 0L, null,
                List.of(new Action(null, new Revision(List.of(new Branch(sha1, "origin/develop"))))),
                List.of(new ChangeSet(List.of(changes))), null);
    }

    private JenkinsBuild running(int number, String sha1) {
        return new JenkinsBuild(number, null, true, 1785831919581L, 0L, null,
                List.of(new Action(null, new Revision(List.of(new Branch(sha1, "origin/develop"))))),
                List.of(new ChangeSet(List.of())), null);
    }

    /** 상세 tree 질의가 돌려주는 형태 — 원인과 소요 시간, 빌드 URL이 함께 온다. */
    private JenkinsBuild detail(int number, String result, String causeDescription, String causeClass,
                                String branchName, ChangeItem change) {
        Revision revision = branchName == null
                ? null
                : new Revision(List.of(new Branch("9197c605", branchName)));
        List<ChangeSet> changeSets = change == null
                ? List.of()
                : List.of(new ChangeSet(List.of(change)));
        return new JenkinsBuild(number, result, false, 1785822834389L, 621L,
                "http://localhost:8088/job/team/job/be-ci/" + number + "/",
                List.of(new Action(List.of(new Cause(causeClass, causeDescription)), null),
                        new Action(null, revision)),
                changeSets, null);
    }
}
