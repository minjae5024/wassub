package com.sixmen.backend.integration.jenkins.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobParameters;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobParameters.DefaultValue;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobParameters.Definition;
import com.sixmen.backend.integration.jenkins.client.JenkinsJobParameters.Property;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse.Parameter;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse.ParameterType;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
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
class JenkinsBuildTriggerServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long WORKSPACE_ID = 1L;
    private static final String JENKINS_URL = "https://jenkins-1.ssafy.com";
    private static final String USERNAME = "admin";
    private static final String DUMMY_API_KEY = "dummy-jenkins-api-key";
    private static final String JOB_NAME = "team/be-ci";

    @Mock
    private JenkinsConnectionRepository connectionRepository;

    @Mock
    private JenkinsClient jenkinsClient;

    @Mock
    private OAuthTokenCipher cipher;

    @Mock
    private WorkspaceToolContextService toolContextService;

    @InjectMocks
    private JenkinsBuildTriggerService service;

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

    private void givenJobParameters(Definition... definitions) {
        JenkinsJobParameters fetched = definitions.length == 0
                ? new JenkinsJobParameters(List.of())
                // Jenkins는 파라미터와 무관한 JobProperty도 함께 준다(주입된 job의 알림 설정 등).
                : new JenkinsJobParameters(List.of(new Property(null), new Property(List.of(definitions))));
        when(jenkinsClient.fetchJobParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME))
                .thenReturn(fetched);
    }

    private Definition definition(String name, String type, Object defaultValue, List<String> choices) {
        return new Definition(name, type, "설명",
                defaultValue == null ? null : new DefaultValue(defaultValue), choices);
    }

    private Definition stringParameter(String name, String defaultValue) {
        return definition(name, "StringParameterDefinition", defaultValue, null);
    }

    private Definition choiceParameter(String name, List<String> choices) {
        return definition(name, "ChoiceParameterDefinition", choices.get(0), choices);
    }

    // ── 파라미터 조회 ──────────────────────────────────────────────────────────

    @DisplayName("파라미터 정의를 화면이 쓸 종류로 바꿔 돌려준다")
    @Test
    void parameters_variousDefinitions_mapsToParameterTypes() {
        // given
        givenConnection();
        givenJobParameters(
                stringParameter("TEXT", "hello"),
                definition("FLAG", "BooleanParameterDefinition", true, null),
                choiceParameter("PICK", List.of("a", "b", "c")));

        // when
        JenkinsJobParametersResponse response = service.parameters(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.jobName()).isEqualTo(JOB_NAME);
        assertThat(response.parameters())
                .extracting(Parameter::name, Parameter::type, Parameter::defaultValue)
                .containsExactly(
                        tuple("TEXT", ParameterType.STRING, "hello"),
                        tuple("FLAG", ParameterType.BOOLEAN, "true"),
                        tuple("PICK", ParameterType.CHOICE, "a"));
    }

    @DisplayName("우리가 형태를 확인하지 않은 파라미터 종류는 OTHER로 준다")
    @Test
    void parameters_unknownDefinitionType_mapsToOther() {
        // given — 플러그인이 추가한 종류
        givenConnection();
        givenJobParameters(definition("BRANCH", "GitParameterDefinition", null, null));

        // when
        JenkinsJobParametersResponse response = service.parameters(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.parameters()).singleElement()
                .extracting(Parameter::type, Parameter::defaultValue)
                .containsExactly(ParameterType.OTHER, null);
    }

    @DisplayName("파라미터 없는 job은 빈 목록을 준다")
    @Test
    void parameters_jobWithoutParameters_returnsEmptyList() {
        // given
        givenConnection();
        givenJobParameters();

        // when
        JenkinsJobParametersResponse response = service.parameters(USER_ID, WORKSPACE_ID, JOB_NAME);

        // then
        assertThat(response.parameters()).isEmpty();
    }

    @DisplayName("멤버가 아니면 파라미터를 조회할 수 없다")
    @Test
    void parameters_notMember_throwsToolContextException() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.parameters(USER_ID, WORKSPACE_ID, JOB_NAME))
                .isInstanceOf(ToolContextException.class);
        verify(jenkinsClient, never()).fetchJobParameters(anyString(), anyString(), anyString(), anyString());
    }

    // ── 빌드 트리거 ────────────────────────────────────────────────────────────

    @DisplayName("파라미터 없는 job은 /build로 트리거한다")
    @Test
    void build_jobWithoutParameters_callsPlainBuild() {
        // given
        givenConnection();
        givenJobParameters();

        // when
        service.build(USER_ID, WORKSPACE_ID, new JenkinsBuildRequest(JOB_NAME, null));

        // then
        verify(jenkinsClient).triggerBuild(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME);
        verify(jenkinsClient, never())
                .triggerBuildWithParameters(anyString(), anyString(), anyString(), anyString(), any());
    }

    @DisplayName("파라미터 있는 job은 /buildWithParameters로 트리거한다")
    @Test
    void build_jobWithParameters_callsBuildWithParameters() {
        // given
        givenConnection();
        givenJobParameters(stringParameter("TEXT", "hello"));
        Map<String, String> given = Map.of("TEXT", "hi");

        // when
        service.build(USER_ID, WORKSPACE_ID, new JenkinsBuildRequest(JOB_NAME, given));

        // then
        verify(jenkinsClient)
                .triggerBuildWithParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, given);
        verify(jenkinsClient, never()).triggerBuild(anyString(), anyString(), anyString(), anyString());
    }

    @DisplayName("파라미터 있는 job에 값을 하나도 안 줘도 /buildWithParameters로 트리거한다")
    @Test
    void build_parameterizedJobWithNoGivenValues_stillCallsBuildWithParameters() {
        // given — /build로 보내면 Jenkins가 400으로 거절한다. 빠진 값은 Jenkins가 기본값으로 채운다
        givenConnection();
        givenJobParameters(stringParameter("TEXT", "hello"));

        // when
        service.build(USER_ID, WORKSPACE_ID, new JenkinsBuildRequest(JOB_NAME, Map.of()));

        // then
        verify(jenkinsClient)
                .triggerBuildWithParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, Map.of());
        verify(jenkinsClient, never()).triggerBuild(anyString(), anyString(), anyString(), anyString());
    }

    @DisplayName("비밀 파라미터가 있는 job은 빌드하지 않고 400으로 거절한다")
    @Test
    void build_jobWithPasswordParameter_throwsBadRequest() {
        // given
        givenConnection();
        givenJobParameters(
                stringParameter("TEXT", "hello"),
                definition("SECRET", "PasswordParameterDefinition", null, null));

        // when & then
        assertThatThrownBy(() -> service.build(USER_ID, WORKSPACE_ID,
                new JenkinsBuildRequest(JOB_NAME, Map.of("TEXT", "hi"))))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("비밀 파라미터");
        verify(jenkinsClient, never())
                .triggerBuildWithParameters(anyString(), anyString(), anyString(), anyString(), any());
    }

    @DisplayName("선택지 밖의 값을 주면 Jenkins를 부르지 않고 400으로 거절한다")
    @Test
    void build_choiceValueNotInChoices_throwsBadRequest() {
        // given — 그대로 넘기면 Jenkins가 500을 준다(실측). 우리가 먼저 막는다
        givenConnection();
        givenJobParameters(choiceParameter("PICK", List.of("a", "b", "c")));

        // when & then
        assertThatThrownBy(() -> service.build(USER_ID, WORKSPACE_ID,
                new JenkinsBuildRequest(JOB_NAME, Map.of("PICK", "zzz"))))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("PICK");
        verify(jenkinsClient, never())
                .triggerBuildWithParameters(anyString(), anyString(), anyString(), anyString(), any());
    }

    @DisplayName("선택지 안의 값이면 그대로 트리거한다")
    @Test
    void build_choiceValueInChoices_triggersBuild() {
        // given
        givenConnection();
        givenJobParameters(choiceParameter("PICK", List.of("a", "b", "c")));
        Map<String, String> given = Map.of("PICK", "b");

        // when
        service.build(USER_ID, WORKSPACE_ID, new JenkinsBuildRequest(JOB_NAME, given));

        // then
        verify(jenkinsClient)
                .triggerBuildWithParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, given);
    }

    @DisplayName("선택형 파라미터에 값을 주지 않으면 검증하지 않는다")
    @Test
    void build_choiceValueOmitted_skipsValidation() {
        // given — Jenkins가 기본값을 쓴다
        givenConnection();
        givenJobParameters(choiceParameter("PICK", List.of("a", "b", "c")));

        // when
        service.build(USER_ID, WORKSPACE_ID, new JenkinsBuildRequest(JOB_NAME, Map.of()));

        // then
        verify(jenkinsClient)
                .triggerBuildWithParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME, Map.of());
    }

    @DisplayName("멤버가 아니면 빌드할 수 없다")
    @Test
    void build_notMember_throwsToolContextException() {
        // given
        doThrow(new ToolContextException(Reason.NOT_MEMBER))
                .when(toolContextService).requireMember(USER_ID, WORKSPACE_ID);

        // when & then
        assertThatThrownBy(() -> service.build(USER_ID, WORKSPACE_ID,
                new JenkinsBuildRequest(JOB_NAME, null)))
                .isInstanceOf(ToolContextException.class);
        verify(jenkinsClient, never()).triggerBuild(anyString(), anyString(), anyString(), anyString());
    }

    @DisplayName("Jenkins 연동이 없으면 404로 거절한다")
    @Test
    void build_withoutConnection_throwsNotFound() {
        // given
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.build(USER_ID, WORKSPACE_ID,
                new JenkinsBuildRequest(JOB_NAME, null)))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("Jenkins 연동이 없습니다");
    }

    @DisplayName("Jenkins에 없는 job이면 조회 단계에서 그대로 실패한다")
    @Test
    void build_jobNotFoundInJenkins_propagatesNotFound() {
        // given
        givenConnection();
        when(jenkinsClient.fetchJobParameters(JENKINS_URL, USERNAME, DUMMY_API_KEY, JOB_NAME))
                .thenThrow(JenkinsApiException.jobNotFound(JOB_NAME));

        // when & then
        assertThatThrownBy(() -> service.build(USER_ID, WORKSPACE_ID,
                new JenkinsBuildRequest(JOB_NAME, null)))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining(JOB_NAME);
        verify(jenkinsClient, never()).triggerBuild(anyString(), anyString(), anyString(), eq(JOB_NAME));
    }
}
