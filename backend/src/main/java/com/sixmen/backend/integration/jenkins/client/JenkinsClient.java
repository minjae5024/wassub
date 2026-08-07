package com.sixmen.backend.integration.jenkins.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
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

    private static final String PLUGINS_SCRIPT_PATH = "scripts/jenkins-plugins.groovy";
    private static final String SETUP_SCRIPT_PATH = "scripts/jenkins-setup.groovy";
    private static final String JOB_SCRIPT_PATH = "scripts/jenkins-job-notification.groovy";
    private static final String PARAMS_PLACEHOLDER = "__PARAMS_BASE64__";
    /**
     * Jenkins가 권한 부족 403에만 붙이는 헤더. CSRF crumb 부재 403에는 없다(실측).
     *
     * @see #mapForbidden(HttpClientErrorException)
     */
    private static final String REQUIRED_PERMISSION_HEADER = "X-Required-Permission";
    /**
     * 파라미터 정의만 뽑는 {@code tree} 질의.
     *
     * <p>대괄호를 {@code %5B}/{@code %5D}로 써 둔 이유는 {@link URI#create}가 query에 날 대괄호를
     * 허용하지 않기 때문이다(RFC 3986). Jenkins는 인코딩된 대괄호를 그대로 받는다(실측).
     */
    private static final String PARAMETERS_TREE_QUERY = "api/json?tree=property%5B"
            + "parameterDefinitions%5Bname,type,description,defaultParameterValue%5Bvalue%5D,choices%5D%5D";
    /**
     * 이력으로 돌려주는 빌드 수. <b>고정값이다</b> — 호출부가 개수를 고를 수 없다.
     *
     * <p>{@code builds[...]{0,5}}는 최신부터 5건을 준다(실측: {@code {0,3}}이 3건).
     */
    private static final int RECENT_BUILD_COUNT = 5;
    /**
     * 이력 목록에 필요한 필드.
     *
     * <p>{@code changeSets}는 커밋 작성자 때문에, {@code lastBuiltRevision}의 {@code SHA1}은
     * <b>변경집합이 빈 빌드를 판정하기 위해</b> 받는다 — 빈 빌드는 직전 빌드와 같은 커밋을 다시
     * 빌드한 경우라 SHA1이 같다(실측). 그 판정 없이는 목록의 사람 칸이 절반 비어 보인다.
     */
    private static final String RECENT_BUILDS_FIELDS = "number,result,building,timestamp"
            + ",actions%5BlastBuiltRevision%5Bbranch%5BSHA1%5D%5D%5D"
            + ",changeSets%5Bitems%5BcommitId,timestamp,author%5BfullName%5D%5D%5D"
            + ",changeSet%5Bitems%5BcommitId,timestamp,author%5BfullName%5D%5D%5D";
    private static final String RECENT_BUILDS_TREE_QUERY = "api/json?tree=builds%5B"
            + RECENT_BUILDS_FIELDS + "%5D%7B0," + RECENT_BUILD_COUNT + "%7D";
    /**
     * 커밋 정보 필드. <b>키를 두 개 요청한다</b> — Pipeline은 {@code changeSets}(배열),
     * Freestyle은 {@code changeSet}(단수)를 쓴다(실측). 대상에 없는 키는 Jenkins가 조용히
     * 생략하므로 둘을 함께 요청해도 안전하다(실측).
     */
    private static final String DETAIL_CHANGE_SETS =
            "changeSets%5Bitems%5BcommitId,msg,timestamp,author%5BfullName%5D%5D%5D"
                    + ",changeSet%5Bitems%5BcommitId,msg,timestamp,author%5BfullName%5D%5D%5D";
    /** 빌드 상세에 필요한 필드. */
    private static final String BUILD_DETAIL_TREE_QUERY = "api/json?tree="
            + "number,result,building,timestamp,duration,url"
            + ",actions%5Bcauses%5B_class,shortDescription%5D"
            + ",lastBuiltRevision%5Bbranch%5BSHA1,name%5D%5D%5D"
            + "," + DETAIL_CHANGE_SETS;
    /**
     * 직전 빌드에서 커밋 정보만 가져오는 질의.
     *
     * <p><b>{@code previousBuild}를 tree 필드로 요청할 수 없다</b>(실측). 직전 빌드가 실재해도
     * JSON export에 그 키가 아예 나오지 않는다 — {@code depth=1}에서도 없다. 대신 Jenkins가
     * {@code {buildPath}previousBuild/}를 URL 세그먼트로 해석해준다. 이렇게 하면 우리가 빌드
     * 번호로 산술을 하지 않아도 된다(ADR-0014 결정 7).
     */
    private static final String PREVIOUS_BUILD_PATH = "previousBuild/";
    private static final String PREVIOUS_BUILD_TREE_QUERY = "api/json?tree=number"
            + ",actions%5BlastBuiltRevision%5Bbranch%5BSHA1%5D%5D%5D"
            + "," + DETAIL_CHANGE_SETS;
    /**
     * 콘솔 로그 <b>평문</b> 경로.
     *
     * <p>우리가 상세 응답에 담는 {@code logUrl}({@code .../console})은 HTML 페이지다. 같은 빌드에서
     * {@code console}이 111 KB, {@code consoleText}가 365 B였다(실측) — 끝 세그먼트만 바꾼다.
     *
     * <p><b>{@code logText/progressiveText}를 쓰지 않는다.</b> 그쪽은 전체 크기를
     * {@code X-Text-Size}로 주고 꼬리만 받을 수 있지만 ANSI escape와 콘솔 노트({@code ha:////})가
     * 섞여 온다. {@code consoleText}는 둘을 이미 제거해서 준다(실측: 양쪽 0줄).
     */
    private static final String CONSOLE_TEXT_PATH = "consoleText";
    /**
     * 콘솔 로그를 읽어들일 상한.
     *
     * <p><b>받아보기 전에 크기를 알 수 없다</b> — {@code consoleText}는 {@code Content-Length}가 없고
     * {@code Transfer-Encoding: chunked}로 온다(실측, 2.541.3·2.568.1 양쪽). 그래서 읽으면서 끊는다.
     *
     * <p>실사용 실패 빌드 7건의 최대가 28.5 KB였다. 그 35배를 상한으로 둔다 — 정상 로그를 자르지
     * 않으면서 무한정 읽지 않는 것이 목적이므로 넉넉한 쪽으로 잡는다. 실제로 AI에 보내는 양은
     * 여기서 다시 앵커 추출로 좁혀진다.
     *
     * <p><b>대용량 로그와 read timeout(30초)의 관계는 측정하지 않았다.</b>
     */
    private static final int CONSOLE_TEXT_MAX_BYTES = 1024 * 1024;
    /** 스크립트가 성공했을 때만 출력하는 접두사. {@code /scriptText}는 실패에도 200을 준다. */
    private static final String RESULT_PREFIX = "SIXMEN_RESULT:";

    private final RestClient restClient;
    private final RestClient setupRestClient;
    private final ObjectMapper objectMapper;

    public JenkinsClient(@Qualifier("jenkinsRestClient") RestClient jenkinsRestClient,
                         @Qualifier("jenkinsSetupRestClient") RestClient jenkinsSetupRestClient,
                         ObjectMapper objectMapper) {
        this.restClient = jenkinsRestClient;
        this.setupRestClient = jenkinsSetupRestClient;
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
     * 연동 setup을 실행한다 — 플러그인 보장 + Webhook Credential upsert.
     *
     * <p><b>Why 스크립트를 두 번 실행하는가</b>: Groovy는 <b>컴파일 시점에</b> import를 해석한다.
     * 플러그인 보장과 Credential 등록을 한 스크립트에 두면, credentials 플러그인이 없는 Jenkins에서는
     * {@code import ...StringCredentialsImpl}이 해석되지 않아 스크립트 전체가 컴파일에 실패하고
     * <b>설치 코드에 도달조차 못 한다</b>(실측: 플러그인 0개 인스턴스에서 import 4개 해석 실패).
     * 그래서 1단계({@code jenkins-plugins.groovy})는 플러그인 클래스를 import하지 않고 core API로만
     * 설치를 보장하고, 2단계({@code jenkins-setup.groovy})가 그 클래스를 쓴다. 1단계에서 동적 설치된
     * 클래스는 재시작 없이 2단계에서 보인다(실측: 0-플러그인 인스턴스에서 40.5초 설치 직후 0.15초에 성공).
     *
     * <p>두 호출 모두 {@code setupRestClient}를 쓴다 — 플러그인 설치가 조회용 30초 예산을 넘긴다.
     *
     * @param credentialId Jenkins Credential ID (예: {@code ssafy-dashboard-123})
     * @param webhookUrl   Credential에 담을 <b>수신 URL 전체</b>(경로 토큰 포함)
     * @throws JenkinsApiException 스크립트 실행 실패 (admin 권한 부족, 업데이트 센터 접근 불가 등)
     */
    public JenkinsSetupResult setup(String jenkinsUrl, String username, String apiKey,
                                    String credentialId, String webhookUrl) {
        JsonNode plugins = runScript(setupRestClient, jenkinsUrl, username, apiKey,
                PLUGINS_SCRIPT_PATH, Map.of());
        JsonNode result = runScript(setupRestClient, jenkinsUrl, username, apiKey, SETUP_SCRIPT_PATH,
                Map.of("credentialId", credentialId, "webhookUrl", webhookUrl));
        return new JenkinsSetupResult(
                plugins.path("pluginActive").asBoolean(false),
                plugins.path("pluginAction").asText(""),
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
     * job의 파라미터 정의를 조회한다.
     *
     * <p>응답의 {@code property[]}에는 파라미터와 무관한 JobProperty도 섞여 오므로
     * {@link JenkinsJobParameters#definitions()}로 걸러서 쓴다.
     *
     * @throws JenkinsApiException job이 없거나(404) 호출에 실패한 경우
     */
    public JenkinsJobParameters fetchJobParameters(String jenkinsUrl, String username, String apiKey,
                                                   String jobFullName) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName) + PARAMETERS_TREE_QUERY;
        try {
            JenkinsJobParameters parameters = restClient.get()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .body(JenkinsJobParameters.class);
            return parameters == null ? new JenkinsJobParameters(List.of()) : parameters;
        } catch (HttpClientErrorException e) {
            throw mapJobError(e, jobFullName);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins 파라미터 조회 중 서버 오류: job={}, status={}", jobFullName, e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /**
     * job의 최근 빌드를 최신순으로 조회한다. 개수는 {@link #RECENT_BUILD_COUNT}로 고정이다.
     *
     * <p>진행 중인 빌드도 함께 온다({@code result}가 {@code null}, {@code building}이 {@code true}).
     *
     * @return 최신순 빌드 목록. 빌드가 한 번도 없었으면 빈 목록
     * @throws JenkinsApiException job이 없거나(404) 호출에 실패한 경우
     */
    public List<JenkinsBuild> fetchRecentBuilds(String jenkinsUrl, String username, String apiKey,
                                                String jobFullName) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName) + RECENT_BUILDS_TREE_QUERY;
        try {
            RecentBuildsResponse response = restClient.get()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .body(RecentBuildsResponse.class);
            if (response == null || response.builds() == null) {
                return List.of();
            }
            return response.builds();
        } catch (HttpClientErrorException e) {
            throw mapJobError(e, jobFullName);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins 빌드 이력 조회 중 서버 오류: job={}, status={}", jobFullName, e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /**
     * 빌드 한 건의 상세를 조회한다.
     *
     * @throws JenkinsApiException job이나 빌드가 없거나(404) 호출에 실패한 경우
     */
    public JenkinsBuild fetchBuild(String jenkinsUrl, String username, String apiKey,
                                   String jobFullName, int buildNumber) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName)
                + buildNumber + "/" + BUILD_DETAIL_TREE_QUERY;
        try {
            JenkinsBuild build = restClient.get()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .body(JenkinsBuild.class);
            if (build == null) {
                throw JenkinsApiException.buildNotFound(jobFullName, buildNumber);
            }
            return build;
        } catch (HttpClientErrorException e) {
            // Why: 404는 job이 없는 것과 빌드 번호가 없는 것을 구분할 수 없다. 둘 다 담는 메시지를
            // 쓴다 — jobNotFound를 그대로 쓰면 번호만 틀렸을 때 "job이 없다"는 거짓이 된다.
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw JenkinsApiException.buildNotFound(jobFullName, buildNumber);
            }
            throw mapJobError(e, jobFullName);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins 빌드 상세 조회 중 서버 오류: job={}, build=#{}, status={}",
                    jobFullName, buildNumber, e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /**
     * 직전 빌드의 커밋 정보를 조회한다. 변경집합이 빈 빌드를 보완할 때만 부른다.
     *
     * <p><b>직전 빌드가 없으면 {@code null}이다.</b> 첫 빌드나 오래된 빌드가 정리된 경우 Jenkins가
     * 404를 주는데(실측), 그것은 실패가 아니라 "없다"는 답이다. 예외로 올리면 커밋 정보를 채우려다
     * 상세 조회 전체가 404가 된다.
     *
     * @return 직전 빌드. 없으면 {@code null}
     * @throws JenkinsApiException 404가 아닌 호출 실패
     */
    public JenkinsBuild fetchPreviousBuild(String jenkinsUrl, String username, String apiKey,
                                           String jobFullName, int buildNumber) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName) + buildNumber + "/"
                + PREVIOUS_BUILD_PATH + PREVIOUS_BUILD_TREE_QUERY;
        try {
            return restClient.get()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .retrieve()
                    .body(JenkinsBuild.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return null;
            }
            throw mapJobError(e, jobFullName);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins 직전 빌드 조회 중 서버 오류: job={}, build=#{}, status={}",
                    jobFullName, buildNumber, e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /**
     * 빌드의 콘솔 로그 평문을 가져온다. 상한({@link #CONSOLE_TEXT_MAX_BYTES})에서 끊는다.
     *
     * <p>진행 중인 빌드도 그때까지의 로그를 준다. 상한에 걸려 끊었을 때는 <b>마지막 줄을 버린다</b> —
     * 바이트 경계에서 자르면 줄이 반토막 나고 한글이 깨진다.
     *
     * @return 콘솔 로그 평문. 로그가 비어 있으면 빈 문자열
     * @throws JenkinsApiException job·빌드가 없거나(404) 호출에 실패한 경우
     */
    public String fetchConsoleText(String jenkinsUrl, String username, String apiKey,
                                   String jobFullName, int buildNumber) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName) + buildNumber + "/"
                + CONSOLE_TEXT_PATH;
        try {
            // Why: body(String.class)를 쓰지 않는다. 크기를 모른 채 전문을 힙에 올리게 되고,
            // exchange 없이는 읽는 중에 끊을 방법이 없다. 대신 상태코드 처리를 직접 해야 한다.
            return restClient.get()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .exchange((request, response) -> {
                        HttpStatusCode status = response.getStatusCode();
                        if (status.isError()) {
                            throw mapConsoleError(status, jobFullName, buildNumber);
                        }
                        try (InputStream body = response.getBody()) {
                            return readCapped(body, jobFullName, buildNumber);
                        }
                    });
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /** {@code consoleText} 응답의 오류 상태 매핑. {@link #mapJobError}와 같은 기준이다. */
    private JenkinsApiException mapConsoleError(HttpStatusCode status, String jobFullName,
                                                int buildNumber) {
        if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
            return JenkinsApiException.unauthorized();
        }
        if (status == HttpStatus.NOT_FOUND) {
            return JenkinsApiException.buildNotFound(jobFullName, buildNumber);
        }
        log.warn("Jenkins 콘솔 로그 조회가 실패했습니다: job={}, build=#{}, status={}",
                jobFullName, buildNumber, status);
        return new JenkinsApiException(HttpStatus.BAD_GATEWAY, "Jenkins 콘솔 로그를 가져올 수 없습니다.");
    }

    /** 상한까지만 읽는다. 상한에 걸리면 온전한 줄까지만 남긴다. */
    private String readCapped(InputStream body, String jobFullName, int buildNumber)
            throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while (buffer.size() < CONSOLE_TEXT_MAX_BYTES && (read = body.read(chunk)) != -1) {
            buffer.write(chunk, 0, Math.min(read, CONSOLE_TEXT_MAX_BYTES - buffer.size()));
        }
        String text = buffer.toString(StandardCharsets.UTF_8);
        if (buffer.size() < CONSOLE_TEXT_MAX_BYTES) {
            return text;
        }
        log.info("Jenkins 콘솔 로그가 상한({} bytes)을 넘어 끊었습니다: job={}, build=#{}",
                CONSOLE_TEXT_MAX_BYTES, jobFullName, buildNumber);
        int lastNewline = text.lastIndexOf('\n');
        return lastNewline < 0 ? text : text.substring(0, lastNewline);
    }

    /**
     * 파라미터 없는 job의 빌드를 트리거한다({@code /build}).
     *
     * <p><b>파라미터 있는 job에 쓰면 Jenkins가 400으로 거절한다</b>(실측). 어느 쪽을 쓸지는
     * 파라미터 정의를 보고 호출부가 정한다.
     */
    public void triggerBuild(String jenkinsUrl, String username, String apiKey, String jobFullName) {
        postBuild(jenkinsUrl, username, apiKey, jobFullName, "build", Map.of());
    }

    /**
     * 파라미터 있는 job의 빌드를 트리거한다({@code /buildWithParameters}).
     *
     * <p><b>파라미터 없는 job에 쓰면 Jenkins가 400으로 거절한다</b>(실측). 정의에 있는데 넘기지
     * 않은 파라미터는 Jenkins가 기본값으로 채운다.
     *
     * @param parameters 파라미터 이름 → 값. 정의에 없는 이름은 Jenkins가 무시한다(실측)
     */
    public void triggerBuildWithParameters(String jenkinsUrl, String username, String apiKey,
                                           String jobFullName, Map<String, String> parameters) {
        postBuild(jenkinsUrl, username, apiKey, jobFullName, "buildWithParameters", parameters);
    }

    /**
     * 빌드 트리거 POST.
     *
     * <p>CSRF crumb을 받지 않는다 — API 토큰 basic auth면 Jenkins가 crumb 검사를 건너뛴다(실측).
     *
     * <p>파라미터는 쿼리스트링이 아니라 폼 본문으로 보낸다. 값에 {@code +}나 공백이 들어갈 때
     * 인코딩을 직접 맞추지 않아도 되고, 한글 값도 그대로 도착하는 것을 실측으로 확인했다.
     *
     * @throws JenkinsApiException job이 없거나(404) 비활성이거나(409) 호출에 실패한 경우
     */
    private void postBuild(String jenkinsUrl, String username, String apiKey, String jobFullName,
                           String action, Map<String, String> parameters) {
        String uri = jenkinsUrl + "/" + JenkinsJobPath.of(jobFullName) + action;

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        parameters.forEach(form::add);

        try {
            // Why: 상태코드를 성공 판정에 쓰지 않는다. 보통 201이지만, 같은 파라미터의 빌드가 이미
            // 큐에 있으면 Jenkins가 합치면서 303을 준다(실측). 빌드 버튼 연타가 정확히 이 경우다.
            restClient.post()
                    .uri(URI.create(uri))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            throw mapJobError(e, jobFullName);
        } catch (HttpServerErrorException e) {
            log.warn("Jenkins 빌드 트리거 중 서버 오류: job={}, status={}", jobFullName, e.getStatusCode());
            throw JenkinsApiException.serverError(e);
        } catch (ResourceAccessException e) {
            throw JenkinsApiException.unreachable(e);
        }
    }

    /** job 대상 REST 호출의 4xx 매핑. 조회와 트리거가 같은 의미로 쓴다. */
    private JenkinsApiException mapJobError(HttpClientErrorException e, String jobFullName) {
        HttpStatusCode status = e.getStatusCode();
        if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
            return JenkinsApiException.unauthorized();
        }
        if (status == HttpStatus.NOT_FOUND) {
            return JenkinsApiException.jobNotFound(jobFullName);
        }
        if (status == HttpStatus.CONFLICT) {
            return JenkinsApiException.jobDisabled(jobFullName);
        }
        log.warn("Jenkins job 호출이 예상 밖 상태로 실패: job={}, status={}", jobFullName, status);
        return JenkinsApiException.serverError(e);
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
        JsonNode result = runScript(restClient, jenkinsUrl, username, apiKey, JOB_SCRIPT_PATH,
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
    private JsonNode runScript(RestClient client, String jenkinsUrl, String username, String apiKey,
                               String scriptPath, Map<String, Object> params) {
        String script = loadGroovyScript(scriptPath).replace(PARAMS_PLACEHOLDER, encodeParams(params));
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("script", script);

        String body;
        try {
            body = client.post()
                    .uri(URI.create(jenkinsUrl + "/scriptText"))
                    .header(HttpHeaders.AUTHORIZATION, basicAuth(username, apiKey))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                throw JenkinsApiException.unauthorized();
            }
            if (e.getStatusCode() == HttpStatus.FORBIDDEN) {
                throw mapForbidden(e);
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
     * {@code POST /scriptText}의 403을 원인별로 갈라준다.
     *
     * <p><b>Why</b>: 두 원인이 같은 403인데 사용자가 할 일이 다르다. 하나로 뭉치면 "URL과 API Key를
     * 확인해 주세요"가 되어 이미 맞는 값을 다시 붙여넣게 만든다.
     *
     * <ul>
     *   <li><b>권한 부족</b> — Jenkins가 {@code X-Required-Permission} 헤더를 붙인다(실측:
     *       {@code hudson.model.Hudson.Administer})</li>
     *   <li><b>CSRF crumb 부재</b> — 그 헤더가 없다(실측). 실질적으로 API 토큰 자리에 계정 비밀번호를
     *       넣었다는 뜻이다. Jenkins는 <b>API 토큰 basic auth에만</b> crumb 검사를 건너뛰므로, 비밀번호로는
     *       연결 검증(GET)은 200으로 통과하고 이 POST만 403이 된다(실측)</li>
     * </ul>
     *
     * <p>자격증명 자체가 틀리면 403이 아니라 401이다(실측: GET·POST 모두).
     *
     * <p><b>응답 본문을 파싱하지 않는다.</b> 사용자가 지정한 임의 URL의 응답을 해석·전달하는 것은
     * SSRF 유출 경로가 된다. 헤더 유무만 본다.
     */
    private JenkinsApiException mapForbidden(HttpClientErrorException e) {
        HttpHeaders headers = e.getResponseHeaders();
        if (headers != null && headers.getFirst(REQUIRED_PERMISSION_HEADER) != null) {
            return JenkinsApiException.adminPermissionRequired();
        }
        return JenkinsApiException.apiTokenRequired();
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

    /** {@code builds[...]{0,N}} 질의의 겉껍데기. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record RecentBuildsResponse(List<JenkinsBuild> builds) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PluginInfo(@JsonProperty("shortName") String shortName,
                      @JsonProperty("active") boolean active) {}
}
