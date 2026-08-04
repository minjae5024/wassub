package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.repository.JenkinsBuildStatusRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.oauth.OAuthTokenException;
import com.sixmen.backend.notification.event.CicdBuildEvent;
import com.sixmen.backend.notification.eventbus.DashboardEventBus;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Webhook 수신 경로는 JWT 없이 열려 있으므로 경로 토큰 비교가 유일한 방어선이다.
 * 실패 분기를 빠뜨리면 인증 없는 공개 엔드포인트가 된다.
 *
 * <p>페이로드는 2026-08-03 실측(Jenkins 2.541.3 / notification plugin 1.18)에서 받은 형태를 쓴다.
 */
@ExtendWith(MockitoExtension.class)
class JenkinsWebhookServiceTest {

    private static final Long WORKSPACE_ID = 1L;
    private static final String SECRET = "correct-webhook-secret";
    /** DB에는 이 값이 저장돼 있다고 가정한다 — 실제 AES-GCM 출력 형식은 아니고, cipher를 mock하므로 임의 문자열이면 된다. */
    private static final String ENCRYPTED_SECRET = "encrypted:" + SECRET;
    private static final String JENKINS_URL = "https://jenkins.example.com";
    private static final String PAYLOAD = payload("job/be-ci/", 42, "FINALIZED", "SUCCESS");

    /**
     * 실측 페이로드에서 우리가 쓰는 필드만 남긴 형태. {@code full_url}은 Jenkins가 자기 설정값을
     * 넣어 신뢰할 수 없으므로 일부러 다른 호스트로 둔다 — 조립에 쓰이면 테스트가 깨진다.
     */
    private static String payload(String jobPath, int buildNumber, String phase, String status) {
        return """
                {"name":"leaf-only","display_name":"leaf-only","url":"%s",
                 "build":{"full_url":"http://localhost:8088/%s%d/","number":%d,"queue_id":114,
                          "timestamp":1785738692123,"duration":7,"phase":"%s","status":"%s",
                          "url":"%s%d/","scm":{"changes":[],"culprits":[]},
                          "log":"","notes":"","artifacts":{}}}
                """.formatted(jobPath, jobPath, buildNumber, buildNumber, phase, status, jobPath, buildNumber);
    }

    @Mock
    private JenkinsConnectionRepository repository;

    @Mock
    private OAuthTokenCipher cipher;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private JenkinsBuildStatusRepository buildStatusRepository;

    @Mock
    private DashboardEventBus eventBus;

    @InjectMocks
    private JenkinsWebhookService service;

    private JenkinsConnection connection() {
        return JenkinsConnection.builder()
                .workspaceId(WORKSPACE_ID)
                .jenkinsUrl(JENKINS_URL)
                .jenkinsUsername("admin")
                .encryptedApiKey("encrypted-key")
                .webhookSecret(ENCRYPTED_SECRET)
                .jenkinsCredentialId("ssafy-dashboard-1")
                .connectionStatus(JenkinsConnectionStatus.ACTIVE)
                .build();
    }

    /** 토큰이 비어있지 않은 케이스에서만 실제로 호출된다 — 빈 토큰은 복호화 전에 걸러진다. */
    private void stubDecryptSucceeds() {
        lenient().when(cipher.decrypt(ENCRYPTED_SECRET)).thenReturn(SECRET);
    }

    private void assertUnauthorized(String receivedToken) {
        assertThatThrownBy(() -> service.receive(WORKSPACE_ID, receivedToken, PAYLOAD))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("경로 토큰이 일치하면 수신에 성공한다")
    void receive_withValidToken_succeeds() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET, PAYLOAD))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("경로 토큰이 다르면 401로 거부한다")
    void receive_withWrongToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized("wrong-secret");
    }

    @Test
    @DisplayName("토큰이 비어 있으면 401로 거부한다")
    void receive_withBlankToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));

        assertUnauthorized("   ");
    }

    @Test
    @DisplayName("토큰이 올바른 값의 접두사이기만 해도 거부한다")
    void receive_withTruncatedToken_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized(SECRET.substring(0, SECRET.length() - 1));
    }

    @Test
    @DisplayName("옛 Bearer 헤더 형식을 경로에 넣어도 거부한다 — 헤더 방식은 폐기됐다")
    void receive_withLegacyBearerValue_rejects() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();

        assertUnauthorized("Bearer " + SECRET);
    }

    @Test
    @DisplayName("연동이 없는 워크스페이스는 404가 아니라 401로 응답해 존재 여부를 노출하지 않는다")
    void receive_whenWorkspaceNotConnected_rejectsWithUnauthorized() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        assertUnauthorized(SECRET);
    }

    @Test
    @DisplayName("저장된 secret 복호화가 실패하면 401로 거부한다")
    void receive_whenDecryptionFails_rejectsWithUnauthorized() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        when(cipher.decrypt(ENCRYPTED_SECRET)).thenThrow(new OAuthTokenException("복호화 실패", new RuntimeException()));

        assertUnauthorized(SECRET);
    }

    /** 토큰 검증을 통과시키는 공통 준비. 빌드 처리 분기만 보는 테스트에서 쓴다. */
    private void stubAuthorized() {
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection()));
        stubDecryptSucceeds();
    }

    private CicdBuildEvent capturePublishedEvent() {
        ArgumentCaptor<CicdBuildEvent> captor = ArgumentCaptor.forClass(CicdBuildEvent.class);
        verify(eventBus).publish(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("처음 받은 job이면 최근 빌드 상태를 저장하고 cicd.build 이벤트를 발행한다")
    void receive_firstBuildOfJob_savesStatusAndPublishesEvent() {
        // given
        stubAuthorized();
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.empty());

        // when
        service.receive(WORKSPACE_ID, SECRET, PAYLOAD);

        // then
        ArgumentCaptor<JenkinsBuildStatus> saved = ArgumentCaptor.forClass(JenkinsBuildStatus.class);
        verify(buildStatusRepository).save(saved.capture());
        assertThat(saved.getValue().getJobFullName()).isEqualTo("be-ci");
        assertThat(saved.getValue().getBuildNumber()).isEqualTo(42);
        assertThat(saved.getValue().getBuildStatus()).isEqualTo("SUCCESS");

        CicdBuildEvent event = capturePublishedEvent();
        assertThat(event.type()).isEqualTo("cicd.build");
        assertThat(event.workspaceId()).isEqualTo(WORKSPACE_ID);
        assertThat(event.jobName()).isEqualTo("be-ci");
        assertThat(event.buildNumber()).isEqualTo(42);
        assertThat(event.status()).isEqualTo("SUCCESS");
    }

    @Test
    @DisplayName("logUrl은 신뢰할 수 없는 full_url이 아니라 저장된 jenkins_url과 상대 경로로 조립한다")
    void receive_finalizedPayload_assemblesLogUrlFromStoredJenkinsUrl() {
        // given
        stubAuthorized();
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.empty());

        // when
        service.receive(WORKSPACE_ID, SECRET, PAYLOAD);

        // then
        assertThat(capturePublishedEvent().logUrl())
                .isEqualTo(JENKINS_URL + "/job/be-ci/42/console");
    }

    @Test
    @DisplayName("폴더 안의 job은 leaf 이름이 아니라 full name을 키로 저장한다")
    void receive_jobInsideFolder_usesFullNameAsKey() {
        // given — 실측에서 name은 leaf(sixmen-probe-job)만 오고 폴더 경로는 url에만 있다
        stubAuthorized();
        String folderedJob = payload("job/my-folder/job/be-ci/", 7, "FINALIZED", "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "my-folder/be-ci"))
                .thenReturn(Optional.empty());

        // when
        service.receive(WORKSPACE_ID, SECRET, folderedJob);

        // then
        CicdBuildEvent event = capturePublishedEvent();
        assertThat(event.jobName()).isEqualTo("my-folder/be-ci");
        assertThat(event.logUrl()).isEqualTo(JENKINS_URL + "/job/my-folder/job/be-ci/7/console");
    }

    /**
     * 멀티브랜치 브랜치 job은 이름 자체에 인코딩이 들어간다. 2026-08-04 실측값이다.
     *
     * <p>브랜치 {@code feature/foo} → job 이름 {@code feature%2Ffoo}, 경로 {@code feature%252Ffoo}.
     * 저장 키가 {@code Job.getFullName()}과 어긋나면 주입 기록과 조인할 수 없다(ADR-0014 결정 1).
     */
    @Test
    @DisplayName("멀티브랜치 브랜치 job은 경로의 이중 인코딩을 되돌려 full name으로 저장한다")
    void receive_multibranchBranchJob_decodesPathSegment() {
        // given — 실측 payload의 url 값
        stubAuthorized();
        String branchJob = payload("job/probe-mb/job/feature%252Ffoo/", 2, "FINALIZED", "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "probe-mb/feature%2Ffoo"))
                .thenReturn(Optional.empty());

        // when
        service.receive(WORKSPACE_ID, SECRET, branchJob);

        // then
        assertThat(capturePublishedEvent().jobName()).isEqualTo("probe-mb/feature%2Ffoo");
    }

    /** Jenkins는 {@code +}를 인코딩하지 않는다(실측: 브랜치 {@code plus+br} → 경로 {@code plus+br}). */
    @Test
    @DisplayName("경로의 +는 공백이 아니라 리터럴 +로 남는다")
    void receive_plusInJobName_isNotTurnedIntoSpace() {
        // given
        stubAuthorized();
        String plusJob = payload("job/probe-mb/job/plus+br/", 1, "FINALIZED", "SUCCESS");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "probe-mb/plus+br"))
                .thenReturn(Optional.empty());

        // when
        service.receive(WORKSPACE_ID, SECRET, plusJob);

        // then
        assertThat(capturePublishedEvent().jobName()).isEqualTo("probe-mb/plus+br");
    }

    /**
     * Jenkins는 job 이름 길이를 제한하지 않는다(실측: 300자도 통과). 컬럼 길이를 넘기면 insert가
     * 실패해 500이 되고, {@code retries=3} 때문에 같은 요청이 네 번 오며 그 500 응답 경로에는
     * 검증 토큰이 실려 있다.
     */
    @Test
    @DisplayName("job full name이 컬럼 길이를 넘으면 저장하지 않고 무시한다")
    void receive_whenJobFullNameTooLong_isIgnored() {
        // given
        stubAuthorized();
        String tooLong = "x".repeat(JenkinsBuildStatus.JOB_FULL_NAME_MAX_LENGTH + 1);

        // when & then
        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET,
                payload("job/" + tooLong + "/", 1, "FINALIZED", "SUCCESS")))
                .doesNotThrowAnyException();
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("FINALIZED가 아닌 phase는 저장도 발행도 하지 않고 무시한다")
    void receive_nonFinalizedPhase_isIgnored() {
        // given
        stubAuthorized();

        // when
        service.receive(WORKSPACE_ID, SECRET, payload("job/be-ci/", 42, "STARTED", null));

        // then
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("저장된 것보다 오래된 빌드 번호가 도착하면 최신 상태를 덮지 않는다")
    void receive_olderBuildNumber_doesNotOverwriteLatest() {
        // given — 42가 저장된 상태에서 41이 뒤늦게 도착
        stubAuthorized();
        JenkinsBuildStatus latest = new JenkinsBuildStatus(WORKSPACE_ID, "be-ci", 42, "SUCCESS");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.of(latest));

        // when
        service.receive(WORKSPACE_ID, SECRET, payload("job/be-ci/", 41, "FINALIZED", "FAILURE"));

        // then
        assertThat(latest.getBuildNumber()).isEqualTo(42);
        assertThat(latest.getBuildStatus()).isEqualTo("SUCCESS");
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("같은 빌드가 재전송되면 무시한다 — 엔드포인트가 retries=3이라 중복 수신이 정상이다")
    void receive_duplicateBuildNumber_isIdempotent() {
        // given
        stubAuthorized();
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.of(new JenkinsBuildStatus(WORKSPACE_ID, "be-ci", 42, "SUCCESS")));

        // when
        service.receive(WORKSPACE_ID, SECRET, PAYLOAD);

        // then
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("더 최신 빌드가 도착하면 기존 행을 갱신한다")
    void receive_newerBuildNumber_updatesExistingRow() {
        // given
        stubAuthorized();
        JenkinsBuildStatus latest = new JenkinsBuildStatus(WORKSPACE_ID, "be-ci", 41, "FAILURE");
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.of(latest));

        // when
        service.receive(WORKSPACE_ID, SECRET, PAYLOAD);

        // then
        assertThat(latest.getBuildNumber()).isEqualTo(42);
        assertThat(latest.getBuildStatus()).isEqualTo("SUCCESS");
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus).publish(any());
    }

    @Test
    @DisplayName("파싱할 수 없는 본문은 예외 없이 넘긴다 — 4xx를 주면 같은 본문이 재전송될 뿐이다")
    void receive_malformedPayload_doesNotThrow() {
        // given
        stubAuthorized();

        // when & then
        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET, "not json"))
                .doesNotThrowAnyException();
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    /**
     * 컨트롤러가 본문을 {@code @RequestBody(required = false)}로 받으므로 null이 실제로 도달한다.
     * 빈 문자열도 마찬가지다.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("본문이 없거나 비어 있으면 예외 없이 넘긴다")
    void receive_whenPayloadIsBlank_doesNotThrow(String blankPayload) {
        // given
        stubAuthorized();

        // when & then
        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET, blankPayload))
                .doesNotThrowAnyException();
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    /** 저장·발행에 필요한 최소 집합에서 하나씩 빼본다. {@link #payload}로는 누락을 표현할 수 없다. */
    private static Stream<Arguments> incompletePayloads() {
        return Stream.of(
                Arguments.of("최상위 url 없음 — job을 식별할 수 없다", """
                        {"build":{"number":1,"phase":"FINALIZED","status":"SUCCESS","url":"job/be-ci/1/"}}"""),
                Arguments.of("build.number 없음", """
                        {"url":"job/be-ci/","build":{"phase":"FINALIZED","status":"SUCCESS","url":"job/be-ci/1/"}}"""),
                Arguments.of("build.status 없음", """
                        {"url":"job/be-ci/","build":{"number":1,"phase":"FINALIZED","url":"job/be-ci/1/"}}"""),
                Arguments.of("build.url 없음 — logUrl을 조립할 수 없다", """
                        {"url":"job/be-ci/","build":{"number":1,"phase":"FINALIZED","status":"SUCCESS"}}""")
        );
    }

    /** FINALIZED여도 저장·발행에 필요한 값이 빠져 있으면 이 이벤트로는 아무것도 할 수 없다. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("incompletePayloads")
    @DisplayName("FINALIZED지만 필요한 값이 빠진 페이로드는 저장도 발행도 하지 않는다")
    void receive_whenRequiredFieldMissing_isIgnored(String missing, String incompletePayload) {
        // given
        stubAuthorized();

        // when
        service.receive(WORKSPACE_ID, SECRET, incompletePayload);

        // then
        verify(buildStatusRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("SSE 발행이 실패해도 웹훅 수신은 성공으로 끝난다")
    void receive_whenEventBusFails_webhookStillSucceeds() {
        // given
        stubAuthorized();
        when(buildStatusRepository.findByWorkspaceIdAndJobFullName(WORKSPACE_ID, "be-ci"))
                .thenReturn(Optional.empty());
        doThrow(new IllegalStateException("발행 실패")).when(eventBus).publish(any());

        // when & then
        assertThatCode(() -> service.receive(WORKSPACE_ID, SECRET, PAYLOAD))
                .doesNotThrowAnyException();
        verify(buildStatusRepository).save(any());
    }
}
