package com.sixmen.backend.integration.jenkins.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Script Console 호출({@code POST /scriptText})의 계약.
 *
 * <p>덮는 것: 연동 setup이 스크립트를 <b>두 번</b> 실행하는지, 어느 호출이 어느 {@code RestClient}를
 * 쓰는지, 403을 원인별로 가르는지.
 */
class JenkinsClientScriptTest {

    private static final String JENKINS_URL = "http://jenkins.example";
    private static final String SCRIPT_TEXT_URI = JENKINS_URL + "/scriptText";

    private MockRestServiceServer restServer;
    private MockRestServiceServer setupServer;
    private JenkinsClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder restBuilder = RestClient.builder();
        RestClient.Builder setupBuilder = RestClient.builder();
        restServer = MockRestServiceServer.bindTo(restBuilder).build();
        setupServer = MockRestServiceServer.bindTo(setupBuilder).build();
        client = new JenkinsClient(restBuilder.build(), setupBuilder.build(), new ObjectMapper());
    }

    @Test
    @DisplayName("setup은 플러그인 보장과 Credential 등록을 스크립트 두 개로 나눠 실행한다")
    void setup_runsPluginScriptThenSetupScript() {
        // Why: 한 스크립트에 합치면 credentials 플러그인이 없는 Jenkins에서 Groovy 컴파일이 실패해
        // 설치 코드에 도달조차 못 한다. 순서가 뒤집히면 같은 결함이 되살아난다.
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(Matchers.containsString("jenkins-plugins.groovy")))
                .andRespond(withSuccess(
                        "SIXMEN_RESULT:{\"pluginActive\":true,\"pluginAction\":\"installed\"}",
                        MediaType.TEXT_PLAIN));
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(Matchers.containsString("jenkins-setup.groovy")))
                .andRespond(withSuccess(
                        "SIXMEN_RESULT:{\"credentialAction\":\"created\"}", MediaType.TEXT_PLAIN));

        JenkinsSetupResult result = client.setup(
                JENKINS_URL, "admin", "token", "ssafy-dashboard-3", "http://wassub.example/hook/tok");

        assertThat(result.pluginActive()).isTrue();
        assertThat(result.pluginAction()).isEqualTo("installed");
        assertThat(result.credentialAction()).isEqualTo("created");
        setupServer.verify();
        restServer.verify();
    }

    @Test
    @DisplayName("setup은 read timeout이 긴 setup 전용 RestClient를 쓴다")
    void setup_usesSetupRestClient() {
        // Why: 플러그인 설치가 조회용 30초 예산을 넘긴다(실측: notification 하나에 27.0초,
        // 플러그인 0개 인스턴스에서 셋 보장에 40.5초). 조회용 클라이언트로 돌아가면 연동이 다시 깨진다.
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andRespond(withSuccess(
                        "SIXMEN_RESULT:{\"pluginActive\":true,\"pluginAction\":\"already-installed\"}",
                        MediaType.TEXT_PLAIN));
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andRespond(withSuccess(
                        "SIXMEN_RESULT:{\"credentialAction\":\"updated\"}", MediaType.TEXT_PLAIN));

        client.setup(JENKINS_URL, "admin", "token", "ssafy-dashboard-3", "http://wassub.example/hook/tok");

        // 조회용 클라이언트에는 아무 요청도 가지 않았다.
        restServer.verify();
    }

    @Test
    @DisplayName("job 스크립트는 조회용 RestClient를 쓴다")
    void listJobs_usesQueryRestClient() {
        restServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "SIXMEN_RESULT:{\"jobs\":[]}", MediaType.TEXT_PLAIN));

        client.listJobs(JENKINS_URL, "admin", "token", "ssafy-dashboard-3");

        restServer.verify();
        setupServer.verify();
    }

    @Test
    @DisplayName("403에 X-Required-Permission이 있으면 Admin 권한 부족으로 안내한다")
    void runScript_forbiddenWithPermissionHeader_reportsMissingAdminPermission() {
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .header("X-Required-Permission", "hudson.model.Hudson.Administer")
                        .body("<html>access denied</html>"));

        assertThatThrownBy(() -> client.setup(
                JENKINS_URL, "admin", "token", "ssafy-dashboard-3", "http://wassub.example/hook/tok"))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("Admin 권한");
    }

    @Test
    @DisplayName("403에 X-Required-Permission이 없으면 비밀번호 대신 API 토큰을 쓰라고 안내한다")
    void runScript_forbiddenWithoutPermissionHeader_reportsApiTokenRequired() {
        // 실측: 비밀번호 basic auth는 "No valid crumb was included in the request" 403이 되고
        // 그 응답에는 X-Required-Permission 헤더가 없다. 연결 검증(GET)은 이미 200으로 통과한 뒤다.
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .body("<html>No valid crumb was included in the request</html>"));

        assertThatThrownBy(() -> client.setup(
                JENKINS_URL, "admin", "password", "ssafy-dashboard-3", "http://wassub.example/hook/tok"))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("API 토큰");
    }

    @Test
    @DisplayName("401은 자격증명 자체가 틀린 것이므로 인증 실패로 안내한다")
    void runScript_unauthorized_reportsAuthenticationFailure() {
        // 실측: 틀린 자격증명은 GET·POST 모두 401이다. 403과 갈라야 메시지가 원인을 가리킨다.
        setupServer.expect(requestTo(SCRIPT_TEXT_URI))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.setup(
                JENKINS_URL, "admin", "wrong", "ssafy-dashboard-3", "http://wassub.example/hook/tok"))
                .isInstanceOf(JenkinsApiException.class)
                .hasMessageContaining("인증에 실패");
    }
}
