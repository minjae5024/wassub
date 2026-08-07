package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult.ContainerItem;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult.JobState;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsJobInjection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse.Outcome;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobInjectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobListResponse;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JenkinsJobInjectionServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WORKSPACE_ID = 1L;
    private static final String JENKINS_URL = "https://jenkins-1.ssafy.com";
    private static final String CREDENTIAL_ID = "ssafy-dashboard-1";
    private static final String DUMMY_API_KEY = "dummy-jenkins-api-key";
    private static final String PLAIN_SECRET = "plain-webhook-secret";
    private static final String BASE_URL = "https://api.example.com";
    /** 주입 시 Credential에 다시 써넣는 수신 URL (ADR-0013). */
    private static final String WEBHOOK_URL =
            BASE_URL + "/api/workspaces/1/jenkins/webhook/" + PLAIN_SECRET;

    @Mock
    private JenkinsConnectionRepository connectionRepository;

    @Mock
    private JenkinsJobInjectionRepository injectionRepository;

    @Mock
    private JenkinsClient jenkinsClient;

    @Mock
    private OAuthTokenCipher cipher;

    @Mock
    private WorkspaceToolContextService toolContextService;

    @Spy
    private JenkinsWebhookUrlFactory webhookUrlFactory = new JenkinsWebhookUrlFactory(BASE_URL);

    @InjectMocks
    private JenkinsJobInjectionService service;

    // ── 픽스처 ────────────────────────────────────────────────────────────────

    private JenkinsConnection connection() {
        return JenkinsConnection.builder()
                .workspaceId(WORKSPACE_ID)
                .jenkinsUrl(JENKINS_URL)
                .jenkinsUsername("admin")
                .encryptedApiKey("encrypted-key")
                .webhookSecret("encrypted-secret")
                .jenkinsCredentialId(CREDENTIAL_ID)
                .connectionStatus(JenkinsConnectionStatus.ACTIVE)
                .build();
    }

    private JobState job(String name, boolean injected, String outcome) {
        return new JobState(name, "PIPELINE", false, injected, outcome, null);
    }

    private JenkinsJobInjection record(String jobFullName) {
        return JenkinsJobInjection.builder()
                .workspaceId(WORKSPACE_ID)
                .jobFullName(jobFullName)
                .itemType("PIPELINE")
                .build();
    }

    private JenkinsJobScriptResult script(String action, JobState... jobs) {
        return new JenkinsJobScriptResult(action, "skipped", List.of(jobs), List.of());
    }

    /** 연동 조회와 API Key 복호화까지 성공하는 기본 상태. */
    private void givenConnected() {
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(Optional.of(connection()));
        when(cipher.decrypt("encrypted-key")).thenReturn(DUMMY_API_KEY);
    }

    private void givenListReturns(JobState... jobs) {
        when(jenkinsClient.listJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID))
                .thenReturn(script("LIST", jobs));
    }

    /**
     * 주입 흐름은 Credential을 맞추면서 조회한다(ADR-0013).
     *
     * <p>URL을 만들려면 평문 시크릿이 필요하므로 복호화 스텁을 함께 둔다 — 동기화가 조회에
     * 붙어 있어 주입 대상이 0건이어도 이 경로를 탄다.
     */
    private void givenSyncListReturns(JobState... jobs) {
        when(cipher.decrypt("encrypted-secret")).thenReturn(PLAIN_SECRET);
        when(jenkinsClient.syncCredentialAndListJobs(JENKINS_URL, "admin", DUMMY_API_KEY,
                CREDENTIAL_ID, WEBHOOK_URL)).thenReturn(script("LIST", jobs));
    }

    private void givenRecords(JenkinsJobInjection... records) {
        when(injectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(records));
    }

    private Map<String, JenkinsJobActionResponse.Result> byName(JenkinsJobActionResponse response) {
        return response.results().stream()
                .collect(Collectors.toMap(JenkinsJobActionResponse.Result::name, Function.identity()));
    }

    // ── 조회 ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("job 목록 조회는 Jenkins 실제 상태(injected)와 DB 기록(recorded)을 모두 반환한다")
    void listJobs_returnsBothActualAndRecordedState() {
        // given
        givenConnected();
        when(jenkinsClient.listJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID))
                .thenReturn(new JenkinsJobScriptResult("LIST", "skipped",
                        List.of(job("be-ci", true, "listed"), job("fe-ci", false, "listed")),
                        List.of(new ContainerItem("team-mb", "MULTIBRANCH"))));
        givenRecords(record("be-ci"));

        // when
        JenkinsJobListResponse response = service.listJobs(USER_ID, WORKSPACE_ID);

        // then
        assertThat(response.jobs()).extracting(
                        JenkinsJobListResponse.Job::name,
                        JenkinsJobListResponse.Job::injected,
                        JenkinsJobListResponse.Job::recorded)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("be-ci", true, true),
                        org.assertj.core.groups.Tuple.tuple("fe-ci", false, false));
        assertThat(response.containers()).extracting(JenkinsJobListResponse.Container::itemType)
                .containsExactly("MULTIBRANCH");
        verify(toolContextService).requireMember(USER_ID, WORKSPACE_ID);
    }

    @Test
    @DisplayName("연동이 없으면 job 목록 조회는 404로 거부된다")
    void listJobs_whenNotConnected_throws() {
        // given
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.listJobs(USER_ID, WORKSPACE_ID))
                .isInstanceOf(JenkinsApiException.class);

        verify(jenkinsClient, never()).listJobs(anyString(), anyString(), anyString(), anyString());
    }

    // ── 주입: 중복 차단과 drift 복구 ───────────────────────────────────────────

    @Test
    @DisplayName("DB 기록과 Jenkins 양쪽에 이미 있으면 Jenkins를 호출하지 않고 건너뛴다")
    void inject_whenAlreadyInjected_skipsJenkinsCall() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", true, "listed"));
        givenRecords(record("be-ci"));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.ALREADY_INJECTED);
        verify(jenkinsClient, never()).injectJobs(anyString(), anyString(), anyString(), anyString(), anyList());
        verify(injectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("DB 기록은 있지만 Jenkins에서 사라졌으면 다시 주입한다(drift 복구)")
    void inject_whenRecordedButMissingInJenkins_reinjects() {
        // given — 사용자가 Jenkins에서 엔드포인트를 직접 지운 상황
        givenConnected();
        givenSyncListReturns(job("be-ci", false, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.injectJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(script("ADD", job("be-ci", true, "injected")));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.REINJECTED);
        // 이미 있는 기록을 갱신하므로 새 레코드를 만들지 않는다.
        verify(injectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Jenkins에는 있고 DB 기록만 없으면 Jenkins를 건드리지 않고 기록만 복구한다")
    void inject_whenInjectedButNotRecorded_restoresRecordOnly() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", true, "listed"));
        givenRecords();

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.RECORD_RESTORED);
        verify(jenkinsClient, never()).injectJobs(anyString(), anyString(), anyString(), anyString(), anyList());
        verify(injectionRepository).save(any(JenkinsJobInjection.class));
    }

    @Test
    @DisplayName("미주입 job은 주입하고 기록을 남긴다")
    void inject_whenNotInjected_injectsAndRecords() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", false, "listed"));
        givenRecords();
        when(jenkinsClient.injectJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(script("ADD", job("be-ci", true, "injected")));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.INJECTED);

        ArgumentCaptor<JenkinsJobInjection> captor = ArgumentCaptor.forClass(JenkinsJobInjection.class);
        verify(injectionRepository).save(captor.capture());
        assertThat(captor.getValue().getJobFullName()).isEqualTo("be-ci");
        assertThat(captor.getValue().getItemType()).isEqualTo("PIPELINE");
        assertThat(captor.getValue().getWorkspaceId()).isEqualTo(WORKSPACE_ID);
    }

    // ── 전건 주입 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("전건 주입은 미주입 job만 Jenkins에 요청하고 이미 주입된 job은 건너뛴다")
    void inject_all_onlyCallsJenkinsForMissingJobs() {
        // given
        givenConnected();
        givenSyncListReturns(
                job("be-ci", true, "listed"),
                job("fe-ci", false, "listed"),
                job("infra", false, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.injectJobs(eq(JENKINS_URL), eq("admin"), eq(DUMMY_API_KEY), eq(CREDENTIAL_ID),
                eq(List.of("fe-ci", "infra"))))
                .thenReturn(script("ADD",
                        job("fe-ci", true, "injected"),
                        job("infra", true, "injected")));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(true, null));

        // then
        Map<String, JenkinsJobActionResponse.Result> results = byName(response);
        assertThat(results.get("be-ci").outcome()).isEqualTo(Outcome.ALREADY_INJECTED);
        assertThat(results.get("fe-ci").outcome()).isEqualTo(Outcome.INJECTED);
        assertThat(results.get("infra").outcome()).isEqualTo(Outcome.INJECTED);
    }

    @Test
    @DisplayName("전건 주입에서 job 하나가 실패해도 나머지는 주입되고 실패 사유가 함께 반환된다")
    void inject_all_whenOneJobFails_othersStillSucceed() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", false, "listed"), job("fe-ci", false, "listed"));
        givenRecords();
        when(jenkinsClient.injectJobs(eq(JENKINS_URL), eq("admin"), eq(DUMMY_API_KEY), eq(CREDENTIAL_ID),
                eq(List.of("be-ci", "fe-ci"))))
                .thenReturn(new JenkinsJobScriptResult("ADD", "updated", List.of(
                        job("be-ci", true, "injected"),
                        new JobState("fe-ci", "PIPELINE", false, false, "failed", "IOException: 저장 실패")),
                        List.of()));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(true, null));

        // then
        Map<String, JenkinsJobActionResponse.Result> results = byName(response);
        assertThat(results.get("be-ci").outcome()).isEqualTo(Outcome.INJECTED);
        assertThat(results.get("fe-ci").outcome()).isEqualTo(Outcome.FAILED);
        assertThat(results.get("fe-ci").error()).contains("저장 실패");
        // 실패한 job은 기록하지 않는다 — 기록하면 알림이 오지 않는 job이 주입됨으로 표시된다.
        verify(injectionRepository).save(any(JenkinsJobInjection.class));
    }

    @Test
    @DisplayName("주입이 예외 없이 끝났는데 엔드포인트가 확인되지 않으면 실패로 처리한다")
    void inject_whenEndpointNotConfirmed_reportsFailure() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", false, "listed"));
        givenRecords();
        when(jenkinsClient.injectJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(script("ADD", job("be-ci", false, "injected")));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.FAILED);
        verify(injectionRepository, never()).save(any());
    }

    @Test
    @DisplayName("주입 대상이 0건이어도 Credential은 현재 수신 URL로 동기화된다")
    void inject_whenNothingToInject_stillSyncsCredential() {
        // given — 전부 이미 주입된 상태. 주소가 바뀌었을 때 실제로 발생하는 상황이다.
        givenConnected();
        givenSyncListReturns(job("be-ci", true, "listed"));
        givenRecords(record("be-ci"));

        // when
        JenkinsJobActionResponse response =
                service.inject(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(true, null));

        // then — 주입할 것이 없어도 Credential은 맞춘다. 동기화를 주입 호출에 두면
        // 정작 주소가 바뀐 이 상황에서 실행되지 않는다(ADR-0013).
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.ALREADY_INJECTED);
        verify(jenkinsClient).syncCredentialAndListJobs(JENKINS_URL, "admin", DUMMY_API_KEY,
                CREDENTIAL_ID, WEBHOOK_URL);
        verify(jenkinsClient, never()).injectJobs(anyString(), anyString(), anyString(),
                anyString(), anyList());
    }

    @Test
    @DisplayName("제거할 때는 Credential을 건드리지 않는다")
    void remove_doesNotResyncCredential() {
        // given
        givenConnected();
        givenListReturns(job("be-ci", true, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.removeJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(script("REMOVE", job("be-ci", false, "removed")));

        // when
        service.remove(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then — 제거하려는 참조를 최신으로 맞출 이유가 없다. 시크릿 복호화도 하지 않는다.
        verify(cipher, never()).decrypt("encrypted-secret");
    }

    @Test
    @DisplayName("Jenkins에 없는 job 이름을 요청하면 NOT_FOUND로 보고하고 주입을 시도하지 않는다")
    void inject_whenJobNotFound_reportsNotFound() {
        // given
        givenConnected();
        givenSyncListReturns(job("be-ci", false, "listed"));
        givenRecords();

        // when
        JenkinsJobActionResponse response = service.inject(
                USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("does-not-exist")));

        // then
        assertThat(byName(response).get("does-not-exist").outcome()).isEqualTo(Outcome.NOT_FOUND);
        verify(jenkinsClient, never()).injectJobs(anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    @DisplayName("OWNER가 아니면 주입할 수 없다")
    void inject_whenNotOwner_rejects() {
        // given
        doThrow(new ToolContextException(Reason.NOT_OWNER))
                .when(toolContextService).requireOwner(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.inject(
                USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(true, null)))
                .isInstanceOf(ToolContextException.class);

        verify(jenkinsClient, never()).listJobs(anyString(), anyString(), anyString(), anyString());
    }

    // ── 제거 ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("제거에 성공하면 DB 기록도 삭제한다")
    void remove_whenSucceeds_deletesRecord() {
        // given
        givenConnected();
        givenListReturns(job("be-ci", true, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.removeJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(script("REMOVE", job("be-ci", false, "removed")));

        // when
        JenkinsJobActionResponse response =
                service.remove(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.REMOVED);
        verify(injectionRepository).deleteByWorkspaceIdAndJobFullNameIn(WORKSPACE_ID, List.of("be-ci"));
    }

    @Test
    @DisplayName("제거가 실패하면 DB 기록을 남겨 재시도할 수 있게 한다")
    void remove_whenFails_keepsRecord() {
        // given
        givenConnected();
        givenListReturns(job("be-ci", true, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.removeJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("be-ci")))
                .thenReturn(new JenkinsJobScriptResult("REMOVE", "skipped", List.of(
                        new JobState("be-ci", "PIPELINE", false, true, "failed", "IOException: 저장 실패")),
                        List.of()));

        // when
        JenkinsJobActionResponse response =
                service.remove(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.FAILED);
        verify(injectionRepository, never())
                .deleteByWorkspaceIdAndJobFullNameIn(eq(WORKSPACE_ID), anyList());
    }

    @Test
    @DisplayName("Jenkins에서 job이 사라졌으면 남은 DB 기록만 정리한다")
    void remove_whenJobGoneFromJenkins_cleansStaleRecord() {
        // given — 기록은 있는데 Jenkins에서 job 자체가 삭제된 상황
        givenConnected();
        givenListReturns(job("fe-ci", false, "listed"));
        givenRecords(record("be-ci"));

        // when
        JenkinsJobActionResponse response =
                service.remove(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(false, List.of("be-ci")));

        // then
        assertThat(byName(response).get("be-ci").outcome()).isEqualTo(Outcome.NOT_FOUND);
        verify(injectionRepository).deleteByWorkspaceIdAndJobFullNameIn(WORKSPACE_ID, List.of("be-ci"));
        verify(jenkinsClient, never()).removeJobs(anyString(), anyString(), anyString(), anyString(), anyList());
    }

    @Test
    @DisplayName("전건 제거는 DB 기록과 Jenkins에 실제로 남아 있는 것의 합집합을 대상으로 한다")
    void remove_all_targetsUnionOfRecordedAndActuallyInjected() {
        // given — be-ci는 기록만, fe-ci는 Jenkins에만 주입돼 있다
        givenConnected();
        givenListReturns(job("be-ci", false, "listed"), job("fe-ci", true, "listed"));
        givenRecords(record("be-ci"));
        when(jenkinsClient.removeJobs(JENKINS_URL, "admin", DUMMY_API_KEY, CREDENTIAL_ID, List.of("fe-ci")))
                .thenReturn(script("REMOVE", job("fe-ci", false, "removed")));

        // when
        JenkinsJobActionResponse response =
                service.remove(USER_ID, WORKSPACE_ID, new JenkinsJobInjectRequest(true, null));

        // then
        Map<String, JenkinsJobActionResponse.Result> results = byName(response);
        assertThat(results.get("be-ci").outcome()).isEqualTo(Outcome.NOT_INJECTED);
        assertThat(results.get("fe-ci").outcome()).isEqualTo(Outcome.REMOVED);
    }
}
