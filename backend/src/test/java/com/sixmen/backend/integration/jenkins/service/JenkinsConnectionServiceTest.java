package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.client.JenkinsSetupResult;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectionResponse;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class JenkinsConnectionServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WORKSPACE_ID = 1L;
    private static final String JENKINS_URL = "https://jenkins-1.ssafy.com";
    private static final String BASE_URL = "https://api.example.com";
    /** 실제 자격증명을 테스트에 넣지 않는다. */
    private static final String DUMMY_API_KEY = "dummy-jenkins-api-key";

    @Mock
    private JenkinsConnectionRepository repository;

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
    private JenkinsConnectionService service;

    /**
     * {@code @Value} 필드는 {@code @InjectMocks}가 채우지 않는다. Credential ID에 환경이
     * 들어가므로(ADR-0012) 테스트에서 명시적으로 주입한다.
     */
    @BeforeEach
    void setActiveProfile() {
        ReflectionTestUtils.setField(service, "activeProfile", "test");
    }

    private JenkinsConnectRequest request() {
        return new JenkinsConnectRequest(JENKINS_URL, "admin", DUMMY_API_KEY);
    }

    private JenkinsConnection connection(JenkinsConnectionStatus status) {
        return JenkinsConnection.builder()
                .workspaceId(WORKSPACE_ID)
                .jenkinsUrl(JENKINS_URL)
                .jenkinsUsername("admin")
                .encryptedApiKey("encrypted-key")
                .webhookSecret("secret")
                .jenkinsCredentialId("ssafy-dashboard-1")
                .connectionStatus(status)
                .build();
    }

    /** setup 스크립트가 플러그인 활성·Credential 생성을 보고한 상황. */
    private void stubSuccessfulSetup(boolean pluginActive) {
        doNothing().when(jenkinsClient).validateConnection(anyString(), anyString(), anyString());
        when(jenkinsClient.setup(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new JenkinsSetupResult(pluginActive, "already-installed", "created"));
        when(cipher.encrypt(anyString())).thenReturn("encrypted-key");
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());
        when(repository.save(any(JenkinsConnection.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    @DisplayName("setup이 플러그인 활성을 보고하면 ACTIVE 상태로 연동이 저장된다")
    void connect_whenPluginActive_savesActiveStatus() {
        // given
        stubSuccessfulSetup(true);

        // when
        JenkinsConnectionResponse response = service.connect(USER_ID, WORKSPACE_ID, request());

        // then
        assertThat(response.connected()).isTrue();
        assertThat(response.connectionStatus()).isEqualTo(JenkinsConnectionStatus.ACTIVE.name());
        assertThat(response.jenkinsUrl()).isEqualTo(JENKINS_URL);
        verify(repository).save(any(JenkinsConnection.class));
    }

    @Test
    @DisplayName("setup이 플러그인 비활성을 보고하면 PENDING_PLUGIN으로 저장한다")
    void connect_whenPluginNotActiveYet_savesPendingStatus() {
        // given
        stubSuccessfulSetup(false);

        // when
        JenkinsConnectionResponse response = service.connect(USER_ID, WORKSPACE_ID, request());

        // then
        assertThat(response.connectionStatus()).isEqualTo(JenkinsConnectionStatus.PENDING_PLUGIN.name());
    }

    @Test
    @DisplayName("Credential ID에 실행 환경을 넣어 dev·prod가 같은 Jenkins를 써도 충돌하지 않는다")
    void connect_credentialIdIncludesActiveProfile() {
        // given
        stubSuccessfulSetup(true);
        ArgumentCaptor<String> credentialId = ArgumentCaptor.forClass(String.class);

        // when
        service.connect(USER_ID, WORKSPACE_ID, request());

        // then — 환경이 없으면 dev와 prod의 1번 워크스페이스가 같은 ID를 놓고 덮어쓴다.
        verify(jenkinsClient).setup(anyString(), anyString(), anyString(),
                credentialId.capture(), anyString());
        assertThat(credentialId.getValue()).isEqualTo("ssafy-dashboard-test-1");
    }

    @Test
    @DisplayName("프로파일이 여럿이면 첫 번째만 Credential ID에 쓴다")
    void connect_whenMultipleProfiles_usesFirstOnly() {
        // given
        ReflectionTestUtils.setField(service, "activeProfile", "prod,metrics");
        stubSuccessfulSetup(true);
        ArgumentCaptor<String> credentialId = ArgumentCaptor.forClass(String.class);

        // when
        service.connect(USER_ID, WORKSPACE_ID, request());

        // then
        verify(jenkinsClient).setup(anyString(), anyString(), anyString(),
                credentialId.capture(), anyString());
        assertThat(credentialId.getValue()).isEqualTo("ssafy-dashboard-prod-1");
    }

    @Test
    @DisplayName("프로파일이 비어 있으면 local로 떨어진다")
    void connect_whenNoProfile_fallsBackToLocal() {
        // given
        ReflectionTestUtils.setField(service, "activeProfile", "");
        stubSuccessfulSetup(true);
        ArgumentCaptor<String> credentialId = ArgumentCaptor.forClass(String.class);

        // when
        service.connect(USER_ID, WORKSPACE_ID, request());

        // then
        verify(jenkinsClient).setup(anyString(), anyString(), anyString(),
                credentialId.capture(), anyString());
        assertThat(credentialId.getValue()).isEqualTo("ssafy-dashboard-local-1");
    }

    @Test
    @DisplayName("Credential에는 경로 토큰이 포함된 수신 URL 전체를 담아 넘긴다")
    void connect_passesTokenizedWebhookUrlToSetup() {
        // given
        stubSuccessfulSetup(true);
        ArgumentCaptor<String> credentialId = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> webhookUrl = ArgumentCaptor.forClass(String.class);

        // when
        service.connect(USER_ID, WORKSPACE_ID, request());

        // then
        verify(jenkinsClient).setup(anyString(), anyString(), anyString(),
                credentialId.capture(), webhookUrl.capture());
        assertThat(credentialId.getValue()).isEqualTo("ssafy-dashboard-test-1");
        assertThat(webhookUrl.getValue())
                .startsWith("https://api.example.com/api/workspaces/1/jenkins/webhook/")
                // 마지막 세그먼트가 secret이며 base64url이라 경로 구분자를 포함하지 않는다.
                .doesNotEndWith("/jenkins/webhook/");
    }

    @Test
    @DisplayName("응답에는 수신 URL을 담지 않는다 — 경로에 토큰이 들어 있어 멤버에게 노출되면 안 된다")
    void connect_responseDoesNotExposeWebhookUrl() {
        // given
        stubSuccessfulSetup(true);

        // when
        JenkinsConnectionResponse response = service.connect(USER_ID, WORKSPACE_ID, request());

        // then — Credential ID만 준다. 사용자는 Jenkins에서 이 ID를 고른다.
        assertThat(response.jenkinsCredentialId()).isEqualTo("ssafy-dashboard-test-1");
    }

    @Test
    @DisplayName("서버 공개 주소가 설정되지 않으면 Jenkins를 건드리기 전에 실패한다")
    void connect_whenPublicBaseUrlMissing_failsBeforeCallingJenkins() {
        // when & then
        ReflectionTestUtils.setField(service, "webhookUrlFactory", new JenkinsWebhookUrlFactory(""));
        assertThatThrownBy(() -> service.connect(USER_ID, WORKSPACE_ID, request()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("public-base-url");

        verify(jenkinsClient, never()).validateConnection(anyString(), anyString(), anyString());
        verify(jenkinsClient, never()).setup(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(repository, never()).save(any(JenkinsConnection.class));
    }

    @Test
    @DisplayName("OWNER가 아니면 연동을 등록할 수 없고 Jenkins를 호출하지도 않는다")
    void connect_whenNotOwner_rejectsBeforeCallingJenkins() {
        // given
        doThrow(new ToolContextException(Reason.NOT_OWNER))
                .when(toolContextService).requireOwner(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.connect(USER_ID, WORKSPACE_ID, request()))
                .isInstanceOf(ToolContextException.class)
                .extracting(exception -> ((ToolContextException) exception).reason())
                .isEqualTo(Reason.NOT_OWNER);

        verify(jenkinsClient, never()).validateConnection(anyString(), anyString(), anyString());
        verify(repository, never()).save(any(JenkinsConnection.class));
    }

    @ParameterizedTest
    @DisplayName("허용되지 않는 Jenkins URL은 외부 호출 전에 거부한다")
    @ValueSource(strings = {
            "file:///etc/passwd",
            "ftp://jenkins.example.com",
            "http://169.254.169.254/latest/meta-data/",
            "https://169.254.169.254/",
            "http://metadata.google.internal/computeMetadata/v1/",
    })
    void connect_whenUrlNotAllowed_rejectsBeforeCallingJenkins(String rawUrl) {
        // given
        JenkinsConnectRequest request = new JenkinsConnectRequest(rawUrl, "admin", DUMMY_API_KEY);

        // when & then
        assertThatThrownBy(() -> service.connect(USER_ID, WORKSPACE_ID, request))
                .isInstanceOf(JenkinsApiException.class);

        verify(jenkinsClient, never()).validateConnection(anyString(), anyString(), anyString());
        verify(repository, never()).save(any(JenkinsConnection.class));
    }

    @Test
    @DisplayName("사설망 주소는 허용한다 — Self-hosted Jenkins가 사설망에 있는 것이 정상이다")
    void connect_allowsPrivateNetworkHost() {
        // given
        JenkinsConnectRequest request =
                new JenkinsConnectRequest("http://host.docker.internal:8088/", "admin", DUMMY_API_KEY);
        doNothing().when(jenkinsClient).validateConnection(anyString(), anyString(), anyString());
        when(jenkinsClient.setup(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new JenkinsSetupResult(true, "already-installed", "created"));
        when(cipher.encrypt(anyString())).thenReturn("encrypted-key");
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());
        when(repository.save(any(JenkinsConnection.class))).thenAnswer(call -> call.getArgument(0));

        // when
        JenkinsConnectionResponse response = service.connect(USER_ID, WORKSPACE_ID, request);

        // then — 끝의 슬래시가 제거된 상태로 저장된다
        assertThat(response.jenkinsUrl()).isEqualTo("http://host.docker.internal:8088");
    }

    @Test
    @DisplayName("연동 상태 조회 시 PENDING_PLUGIN 상태이면 플러그인 재확인 후 ACTIVE로 갱신된다")
    void getConnection_whenPendingPlugin_activatesOnConfirmation() {
        // given
        JenkinsConnection connection = connection(JenkinsConnectionStatus.PENDING_PLUGIN);
        when(repository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.of(connection));
        when(repository.save(any(JenkinsConnection.class))).thenAnswer(call -> call.getArgument(0));
        when(cipher.decrypt("encrypted-key")).thenReturn("raw-key");
        when(jenkinsClient.isNotificationPluginInstalled(JENKINS_URL, "admin", "raw-key")).thenReturn(true);

        // when
        JenkinsConnectionResponse response = service.getConnection(USER_ID, WORKSPACE_ID);

        // then
        assertThat(response.connected()).isTrue();
        assertThat(response.connectionStatus()).isEqualTo(JenkinsConnectionStatus.ACTIVE.name());
        assertThat(connection.getConnectionStatus()).isEqualTo(JenkinsConnectionStatus.ACTIVE);
    }

    @Test
    @DisplayName("워크스페이스 멤버가 아니면 연동 상태를 조회할 수 없다")
    void getConnection_whenNotMember_rejects() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.getConnection(USER_ID, WORKSPACE_ID))
                .isInstanceOf(ToolContextException.class);

        verify(repository, never()).findByWorkspaceId(WORKSPACE_ID);
    }

    @Test
    @DisplayName("연동 해제 시 해당 워크스페이스의 Jenkins 연동과 웹훅 주입 기록을 함께 삭제한다")
    void disconnect_deletesConnection() {
        // when
        service.disconnect(USER_ID, WORKSPACE_ID);

        // then
        verify(toolContextService).requireOwner(USER_ID, WORKSPACE_ID);
        verify(injectionRepository).deleteByWorkspaceId(WORKSPACE_ID);
        verify(repository).deleteByWorkspaceId(WORKSPACE_ID);
    }

    @Test
    @DisplayName("OWNER가 아니면 연동을 해제할 수 없다")
    void disconnect_whenNotOwner_rejects() {
        // given
        doThrow(new ToolContextException(Reason.NOT_OWNER))
                .when(toolContextService).requireOwner(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.disconnect(USER_ID, WORKSPACE_ID))
                .isInstanceOf(ToolContextException.class);

        verify(repository, never()).deleteByWorkspaceId(WORKSPACE_ID);
        verify(injectionRepository, never()).deleteByWorkspaceId(WORKSPACE_ID);
    }
}
