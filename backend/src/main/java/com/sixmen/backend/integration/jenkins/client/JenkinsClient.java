package com.sixmen.backend.integration.jenkins.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Jenkins REST API + Script Console 호출.
 *
 * <p>외부 HTTP 호출은 이 클래스 안에서만 한다. 서비스와 컨트롤러는 raw 응답이나 자격증명을
 * 다루지 않는다.
 *
 * <p>모든 호출은 HTTP Basic Auth를 사용한다 ({@code username:apiKey} Base64 인코딩).
 */
@Slf4j
@Component
public class JenkinsClient {

    private static final String SETUP_SCRIPT_PATH = "scripts/jenkins-setup.groovy";
    private static final String JOB_SCRIPT_PATH = "scripts/jenkins-job-notification.groovy";
    private static final String PARAMS_PLACEHOLDER = "__PARAMS_BASE64__";
    /** 스크립트가 성공했을 때만 출력하는 접두사. {@code /scriptText}는 실패에도 200을 준다. */
    private static final String RESULT_PREFIX = "SIXMEN_RESULT:";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public JenkinsClient(RestClient jenkinsRestClient, ObjectMapper objectMapper) {
        this.restClient = jenkinsRestClient;
        this.objectMapper = objectMapper;
    }

    /**
     * Jenkins 연결 및 인증 유효성 검증.
     *
     * <p>GET {jenkinsUrl}/api/json 을 호출해 응답이 오면 연결 성공으로 판단한다.
     *
     * @throws JenkinsApiException 연결 실패 또는 인증 오류
     */
    public void validateConnection(String jenkinsUrl, String username, String apiKey) {
        try {
            restClient.get()
                    .uri(URI.create(jenkinsUrl + "/api/json"))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED || e.getStatusCode() == HttpStatus.FORBIDDEN) {
                throw JenkinsApiException.unauthorized();
            }
            log.warn("Jenkins connection validation failed with client error: {}", e.getStatusCode());
            throw JenkinsApiException.unreachable(e);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins server error during connection validation: {}", e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            log.warn("Jenkins unreachable at {}: {}", jenkinsUrl, e.getMessage());
            throw JenkinsApiException.unreachable(e);
        }
    }

    /**
     * Notification 플러그인 설치 여부 조회.
     *
     * @return {@code true} if the notification plugin is already installed and active
     */
    public boolean isNotificationPluginInstalled(String jenkinsUrl, String username, String apiKey) {
        try {
            PluginManagerResponse response = restClient.get()
                    .uri(URI.create(jenkinsUrl + "/pluginManager/api/json?depth=1"))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .body(PluginManagerResponse.class);
            if (response == null || response.plugins() == null) {
                return false;
            }
            return response.plugins().stream()
                    .anyMatch(p -> "notification".equals(p.shortName()) && p.active());
        } catch (RestClientException e) {
            // Why: 여기서 예외를 던지면 연동 상태 조회 자체가 실패한다. 확인 못 한 것과 미설치를
            // 같게 취급하되, 원인은 로그에 남긴다(권한 부족·네트워크 오류를 구분해야 한다).
            log.warn("Jenkins 플러그인 상태 확인 실패 — 미설치로 취급한다: url={}, cause={}",
                    jenkinsUrl, e.toString());
            return false;
        }
    }

    /**
     * 연동 setup 스크립트를 실행한다 — Notification 플러그인 보장 + Webhook Credential upsert.
     *
     * @param credentialId Jenkins Credential ID (예: {@code ssafy-dashboard-123})
     * @param webhookUrl   Credential에 담을 <b>수신 URL 전체</b>(경로 토큰 포함)
     * @throws JenkinsApiException 스크립트 실행 실패 (admin 권한 부족, 업데이트 센터 접근 불가 등)
     */
    public JenkinsSetupResult setup(String jenkinsUrl, String username, String apiKey,
                                    String credentialId, String webhookUrl) {
        JsonNode result = runScript(jenkinsUrl, username, apiKey, SETUP_SCRIPT_PATH,
                Map.of("credentialId", credentialId, "webhookUrl", webhookUrl));
        return new JenkinsSetupResult(
                result.path("pluginActive").asBoolean(false),
                result.path("pluginAction").asText(""),
                result.path("credentialAction").asText(""));
    }

    /**
     * job 목록과 우리 엔드포인트 주입 여부를 조회한다. Jenkins 상태를 바꾸지 않는다.
     *
     * @param credentialId 우리 엔드포인트를 식별하는 Credential ID
     */
    public JenkinsJobScriptResult listJobs(String jenkinsUrl, String username, String apiKey,
                                           String credentialId) {
        return runJobScript(jenkinsUrl, username, apiKey, "LIST", credentialId, "", List.of());
    }

    /**
     * Credential을 현재 수신 URL로 맞추면서 job 목록을 조회한다. 주입 흐름의 첫 호출이다.
     *
     * <p><b>Why: 동기화를 주입이 아니라 조회에 붙인다.</b> 주소가 바뀌어도 job 설정은 Credential
     * 이름만 참조하므로 그대로다. 그래서 "모든 job이 이미 주입됨" 상태가 되고 주입 대상이 0건이
     * 된다. 동기화를 주입 호출에 두면 정작 고쳐야 할 그 상황에서 실행되지 않는다(ADR-0013).
     *
     * @param webhookUrl Credential에 써넣을 수신 URL 전체. 갱신이 실패하면 스크립트가 예외를 던진다
     */
    public JenkinsJobScriptResult syncCredentialAndListJobs(
            String jenkinsUrl, String username, String apiKey,
            String credentialId, String webhookUrl) {
        return runJobScript(jenkinsUrl, username, apiKey, "LIST", credentialId, webhookUrl, List.of());
    }

    /**
     * 지정한 job에만 우리 엔드포인트를 주입한다. 목록에 없는 job은 건드리지 않는다.
     *
     * <p>이미 주입된 job은 {@code unchanged}로 돌아온다 — 같은 요청을 두 번 보내도 엔드포인트가
     * 중복되지 않는다(ADR-0010 결정 8).
     *
     * <p>Credential은 {@link #syncCredentialAndListJobs}가 앞서 맞춰둔다.
     */
    public JenkinsJobScriptResult injectJobs(String jenkinsUrl, String username, String apiKey,
                                             String credentialId, List<String> jobNames) {
        return runJobScript(jenkinsUrl, username, apiKey, "ADD", credentialId, "", jobNames);
    }

    /**
     * 지정한 job에서 우리 엔드포인트만 제거한다. 팀이 직접 설정한 다른 엔드포인트는 남긴다.
     *
     * <p>Credential은 건드리지 않는다 — 제거하려는 참조를 굳이 최신으로 맞출 이유가 없다.
     */
    public JenkinsJobScriptResult removeJobs(String jenkinsUrl, String username, String apiKey,
                                             String credentialId, List<String> jobNames) {
        return runJobScript(jenkinsUrl, username, apiKey, "REMOVE", credentialId, "", jobNames);
    }

    /**
     * job 주입 스크립트를 실행한다.
     *
     * <p>Why: 결과를 {@code path().asText()}로 하나씩 꺼내지 않고 {@code convertValue}로 매핑한다.
     * job 목록은 길이가 가변인 배열이라 수동 파싱이 길어지고, 필드가 늘 때마다 빠뜨리기 쉽다.
     */
    private JenkinsJobScriptResult runJobScript(String jenkinsUrl, String username, String apiKey,
                                                String action, String credentialId,
                                                String webhookUrl, List<String> jobNames) {
        JsonNode result = runScript(jenkinsUrl, username, apiKey, JOB_SCRIPT_PATH,
                Map.of("action", action, "credentialId", credentialId,
                        "webhookUrl", webhookUrl, "jobNames", jobNames));
        try {
            return objectMapper.convertValue(result, JenkinsJobScriptResult.class);
        } catch (IllegalArgumentException exception) {
            log.error("Jenkins job 스크립트 결과 매핑 실패. action={}, result={}", action, result, exception);
            throw JenkinsApiException.scriptFailed("스크립트 결과를 해석할 수 없습니다.");
        }
    }

    /**
     * Groovy 스크립트를 Script Console에서 실행하고 결과 JSON을 돌려준다.
     *
     * <p><b>파라미터는 base64(JSON)로 치환해 넣는다.</b> 값을 문자열로 이어붙이면 job 이름 등
     * 사용자 입력으로 Groovy 주입이 가능하다. base64 알파벳은 문자열 리터럴을 벗어날 수 없다.
     *
     * @throws JenkinsApiException 호출 실패 또는 스크립트가 결과를 반환하지 않은 경우
     */
    private JsonNode runScript(String jenkinsUrl, String username, String apiKey,
                               String scriptPath, Map<String, Object> params) {
        String script = loadGroovyScript(scriptPath).replace(PARAMS_PLACEHOLDER, encodeParams(params));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("script", script);

        String body;
        try {
            body = restClient.post()
                    .uri(URI.create(jenkinsUrl + "/scriptText"))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED || e.getStatusCode() == HttpStatus.FORBIDDEN) {
                throw JenkinsApiException.unauthorized();
            }
            throw JenkinsApiException.scriptFailed(e.getStatusCode().toString());
        } catch (HttpServerErrorException e) {
            // Why: 응답 본문을 예외 메시지에 넣지 않는다. 그 메시지는 그대로 API 응답이 되므로,
            // 사용자가 지정한 임의 URL의 응답을 되돌려주는 SSRF 유출 경로가 된다. 본문은 로그에만.
            log.warn("Jenkins script console returned server error: status={}, body={}",
                    e.getStatusCode(), e.getResponseBodyAsString());
            throw JenkinsApiException.scriptFailed(e.getStatusCode().toString());
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }

        return parseScriptResult(body);
    }

    /**
     * 스크립트 출력에서 결과 JSON을 뽑는다.
     *
     * <p><b>Why</b>: {@code /scriptText}는 스크립트가 예외를 던져도 <b>HTTP 200</b>과 스택트레이스
     * 본문을 돌려준다. 상태코드로는 성공을 판정할 수 없으므로 스크립트가 마지막에 출력하는
     * {@code SIXMEN_RESULT:} 접두사가 있는지로 판정한다.
     */
    private JsonNode parseScriptResult(String body) {
        int marker = body == null ? -1 : body.lastIndexOf(RESULT_PREFIX);
        if (marker < 0) {
            log.error("Jenkins script did not return a result. output={}", body);
            throw JenkinsApiException.scriptFailed("스크립트가 결과를 반환하지 않았습니다.");
        }
        String json = body.substring(marker + RESULT_PREFIX.length()).trim();
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            log.error("Jenkins script result is not valid JSON. json={}", json, e);
            throw JenkinsApiException.scriptFailed("스크립트 결과를 해석할 수 없습니다.");
        }
    }

    private String encodeParams(Map<String, Object> params) {
        try {
            return Base64.getEncoder().encodeToString(objectMapper.writeValueAsBytes(params));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to encode Jenkins script parameters", e);
        }
    }

    // ── 내부 유틸리티 ─────────────────────────────────────────────────────────

    private String basicAuth(String username, String apiKey) {
        String credentials = username + ":" + apiKey;
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private String loadGroovyScript(String scriptPath) {
        try (InputStream is = new ClassPathResource(scriptPath).getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load Groovy script: " + scriptPath, e);
        }
    }

    // ── 내부 응답 record ──────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PluginManagerResponse(List<PluginInfo> plugins) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PluginInfo(@JsonProperty("shortName") String shortName,
                      @JsonProperty("active") boolean active) {}
}
