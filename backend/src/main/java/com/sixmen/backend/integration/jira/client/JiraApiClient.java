package com.sixmen.backend.integration.jira.client;

import com.sixmen.backend.integration.jira.client.dto.JiraBoardsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraSprintsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraTransitionsResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraUserSearchResult;
import com.sixmen.backend.integration.jira.exception.JiraApiException;
import com.sixmen.backend.integration.jira.service.JiraAccessContext;
import com.sixmen.backend.integration.jira.service.JiraRateLimitGuard;
import com.sixmen.backend.integration.jira.service.JiraWorkspaceConnectionService;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;

/**
 * Jira REST 호출.
 *
 * <p>토큰 해결·갱신·재시도를 이 경계 안에서 끝낸다. 상위 서비스는 userId만 넘기고 토큰의 존재를
 * 알지 못한다(code-conventions「인증과 외부 연동」).
 *
 * <p><b>401 처리</b>: 저장된 만료 시각이 실제와 어긋날 수 있으므로(서버 시계 차이, 사용자의 앱
 * 접근 철회 등) 401을 받으면 강제 갱신 후 <b>1회만</b> 재시도한다. 재시도도 401이면 재연동이
 * 필요한 상태로 보고 그대로 401을 올린다.
 *
 * <p><b>429 처리</b>: 429를 받으면 {@link JiraRateLimitGuard}에 {@code Retry-After} 만큼 보류를
 * 걸고, 이후 호출은 Jira에 나가기 전에 즉시 429로 끊는다. 429를 받고도 같은 속도로 계속 때리면
 * 제한이 풀리지 않는다. 특히 {@link #allSprintIssues}처럼 페이지를 도는 호출에서 효과가 크다.
 */
@Slf4j
@Component
public class JiraApiClient {

    /** Agile API의 페이지 상한. 실측 스프린트가 52건이라 페이지네이션이 실제로 필요하다. */
    private static final int PAGE_SIZE = 50;
    /** 페이지네이션 무한루프 방지용 상한 (50 × 40 = 2000건). */
    private static final int MAX_PAGES = 40;

    private final RestClient restClient;
    private final JiraWorkspaceConnectionService connectionService;
    private final JiraRateLimitGuard rateLimitGuard;

    public JiraApiClient(
            @Qualifier("jiraApiRestClient") RestClient restClient,
            JiraWorkspaceConnectionService connectionService,
            JiraRateLimitGuard rateLimitGuard
    ) {
        this.restClient = restClient;
        this.connectionService = connectionService;
        this.rateLimitGuard = rateLimitGuard;
    }

    /**
     * 연동 계정이 접근 가능한 보드 목록.
     */
    public JiraBoardsResponse boards(Long userId) {
        return get(userId, JiraBoardsResponse.class,
                (cloudId, uri) -> uri.path(agile(cloudId, "/board"))
                        .queryParam("maxResults", PAGE_SIZE)
                        .build());
    }

    /**
     * email로 Jira 사용자를 찾아 accountId를 얻는다. (read:jira-user 스코프 필요)
     *
     * <p>팀 공유 토큰 모델에서 {@code assignee = currentUser()} 대신 각 멤버의 accountId로 질의하기
     * 위해 쓴다. 매칭이 없으면 empty.
     */
    public Optional<String> searchAccountId(Long userId, String email) {
        JiraUserSearchResult[] results = get(userId, JiraUserSearchResult[].class,
                (cloudId, uri) -> uri.path(api3(cloudId, "/user/search"))
                        .queryParam("query", email)
                        .build());
        if (results == null) {
            return Optional.empty();
        }
        return Arrays.stream(results)
                .map(JiraUserSearchResult::accountId)
                .filter(id -> id != null && !id.isBlank())
                .findFirst();
    }

    /**
     * 보드 1건. <b>접근 권한 확인용</b>이다.
     *
     * <p>요청자 본인 토큰으로 호출하므로, 볼 수 없는 보드면 Jira가 403/404를 반환한다. 목록을
     * 받아 와서 포함 여부를 보는 방식은 페이지네이션 상한에 걸릴 수 있어 쓰지 않는다.
     */
    public JiraBoardsResponse.Board board(Long userId, long boardId) {
        return get(userId, JiraBoardsResponse.Board.class,
                (cloudId, uri) -> uri.path(agile(cloudId, "/board/" + boardId)).build());
    }

    /**
     * 보드의 활성 스프린트. 없으면 {@code values}가 빈 목록으로 온다.
     */
    public JiraSprintsResponse activeSprints(Long userId, long boardId) {
        return get(userId, JiraSprintsResponse.class,
                (cloudId, uri) -> uri.path(agile(cloudId, "/board/" + boardId + "/sprint"))
                        .queryParam("state", "active")
                        .build());
    }

    /**
     * 스프린트의 전체 이슈. {@code total}까지 페이지를 넘겨 모두 모은다.
     */
    public List<JiraIssuesResponse.Issue> allSprintIssues(Long userId, long sprintId) {
        List<JiraIssuesResponse.Issue> collected = new ArrayList<>();

        for (int page = 0; page < MAX_PAGES; page++) {
            int startAt = page * PAGE_SIZE;
            final int offset = startAt;
            JiraIssuesResponse response = get(userId, JiraIssuesResponse.class,
                    (cloudId, uri) -> uri.path(agile(cloudId, "/sprint/" + sprintId + "/issue"))
                            .queryParam("fields", "summary,status,assignee,priority,issuetype")
                            .queryParam("maxResults", PAGE_SIZE)
                            .queryParam("startAt", offset)
                            .build());

            collected.addAll(response.issuesOrEmpty());
            if (collected.size() >= response.total() || response.issuesOrEmpty().isEmpty()) {
                return collected;
            }
        }

        log.warn("스프린트 이슈 페이지 상한에 도달했습니다: sprintId={}, 수집={}", sprintId, collected.size());
        return collected;
    }

    /**
     * 보드 이슈를 JQL로 조회한다.
     *
     * <p><b>jql은 인코딩하지 않은 원본</b>을 넘겨야 한다. 미리 인코딩한 값을 주면
     * {@code queryParam}이 한 번 더 인코딩해 {@code %}가 {@code %25}가 되고, Jira가
     * {@code 400 "% 은 예약된 JQL 글자"}를 반환한다.
     */
    public JiraIssuesResponse boardIssues(Long userId, long boardId, String jql, String fields, int maxResults) {
        return get(userId, JiraIssuesResponse.class,
                (cloudId, uri) -> uri.path(agile(cloudId, "/board/" + boardId + "/issue"))
                        .queryParam("jql", jql)
                        .queryParam("fields", fields)
                        .queryParam("maxResults", maxResults)
                        .build());
    }

    /**
     * 이슈 1건의 상세. 선행 관계 표시에 쓰므로 {@code issuelinks}를 함께 요청한다.
     *
     * <p>링크의 상대 이슈에는 {@code summary}·{@code status}·{@code priority}가 함께 실려 오므로
     * dependency 표시에 추가 호출이 필요 없다.
     */
    public JiraIssuesResponse.Issue issueDetail(Long userId, String issueKey, String fields) {
        return get(userId, JiraIssuesResponse.Issue.class,
                (cloudId, uri) -> uri.path(api3(cloudId, "/issue/" + issueKey))
                        .queryParam("fields", fields)
                        .build());
    }

    /**
     * 현재 상태에서 적용 가능한 전이 목록.
     *
     * <p>Jira는 상태를 직접 설정할 수 없고 전이로만 바꾼다. 목표 상태로 가는 전이가 여기 없으면
     * 워크플로가 그 이동을 허용하지 않는다는 뜻이다.
     */
    public JiraTransitionsResponse availableTransitions(Long userId, String issueKey) {
        return get(userId, JiraTransitionsResponse.class,
                (cloudId, uri) -> uri.path(api3(cloudId, "/issue/" + issueKey + "/transitions"))
                        .queryParam("expand", "transitions.fields")
                        .build());
    }

    /**
     * 전이를 적용해 이슈 상태를 바꾼다. 성공 시 Jira는 204를 반환한다.
     *
     * <p>이 클래스의 유일한 쓰기 호출이다. 토큰 갱신·401 재시도·429 보류·오류 변환은 조회와 같은
     * 실행 경로를 그대로 탄다.
     */
    public void applyTransition(Long userId, String issueKey, String transitionId) {
        execute(userId, Void.class,
                (cloudId, uri) -> uri.path(api3(cloudId, "/issue/" + issueKey + "/transitions")).build(),
                Map.of("transition", Map.of("id", transitionId)));
    }

    private static String agile(String cloudId, String path) {
        return "/ex/jira/" + cloudId + "/rest/agile/1.0" + path;
    }

    /** 이슈 상세·전이는 Agile이 아니라 플랫폼 REST v3에 있다. */
    private static String api3(String cloudId, String path) {
        return "/ex/jira/" + cloudId + "/rest/api/3" + path;
    }

    /**
     * 토큰을 붙여 GET을 수행하고, 401이면 강제 갱신 후 1회 재시도한다.
     *
     * <p>보류 중이면 <b>토큰을 해석하기도 전에</b> 끊는다. 429를 받은 직후 재요청은 상황을
     * 악화시키기만 한다.
     */
    private <T> T get(Long userId, Class<T> responseType, UriFactory uriFactory) {
        return execute(userId, responseType, uriFactory, null);
    }

    /**
     * 토큰을 붙여 호출하고, 401이면 강제 갱신 후 1회 재시도한다.
     *
     * <p>{@code body}가 null이면 GET, 아니면 POST다. <b>쓰기도 같은 경로를 타야</b> 갱신·재시도·
     * 보류·오류 변환 정책이 조회와 어긋나지 않는다.
     */
    private <T> T execute(Long userId, Class<T> responseType, UriFactory uriFactory, Object body) {
        if (rateLimitGuard.isOnHold(userId)) {
            log.debug("Jira 호출 보류 중이라 요청을 건너뜁니다. userId={}", userId);
            throw JiraApiException.rateLimited();
        }

        JiraAccessContext context = connectionService.accessContext(userId);
        try {
            return call(context, responseType, uriFactory, body);
        } catch (HttpClientErrorException.Unauthorized e) {
            log.info("Jira 401 수신 — 토큰 갱신 후 1회 재시도합니다. userId={}", userId);
            JiraAccessContext refreshed = connectionService.forceRefresh(userId);
            try {
                return call(refreshed, responseType, uriFactory, body);
            } catch (HttpClientErrorException.Unauthorized retryFailure) {
                throw JiraApiException.unauthorized();
            } catch (RestClientException retryFailure) {
                throw translate(retryFailure, userId);
            }
        } catch (RestClientException e) {
            throw translate(e, userId);
        }
    }

    private <T> T call(JiraAccessContext context, Class<T> responseType, UriFactory uriFactory, Object body) {
        Function<UriBuilder, URI> uri = builder -> uriFactory.build(context.cloudId(), builder);

        RestClient.RequestHeadersSpec<?> request = body == null
                ? restClient.get().uri(uri)
                : restClient.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body);

        return request
                .header("Authorization", "Bearer " + context.accessToken())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(responseType);
    }

    /**
     * 외부 오류를 우리 응답으로 옮긴다. (위젯-구현-계획 §4.7)
     *
     * <p>Jira 응답 본문은 내부 구현 정보라 메시지에 담지 않고 로그에만 남긴다.
     */
    private JiraApiException translate(RestClientException e, Long userId) {
        if (e instanceof HttpClientErrorException clientError) {
            HttpStatus status = HttpStatus.resolve(clientError.getStatusCode().value());
            log.warn("Jira 호출 실패: status={}, userId={}", clientError.getStatusCode(), userId);
            if (status == HttpStatus.FORBIDDEN) {
                return JiraApiException.forbidden();
            }
            if (status == HttpStatus.TOO_MANY_REQUESTS) {
                String retryAfter = clientError.getResponseHeaders() == null ? null
                        : clientError.getResponseHeaders().getFirst("Retry-After");
                log.warn("Jira API Rate-Limit(429) 수신: userId={}, Retry-After={}", userId, retryAfter);
                // 다음 호출부터 Jira에 나가지 않도록 보류를 건다. 401 재시도 경로에서 온 429도
                // 이 메서드를 지나므로 두 경로가 함께 처리된다.
                rateLimitGuard.hold(userId, retryAfter);
                return JiraApiException.rateLimited();
            }
            if (status == HttpStatus.NOT_FOUND) {
                return new JiraApiException(HttpStatus.NOT_FOUND, "Jira에서 해당 리소스를 찾을 수 없습니다.");
            }
            if (status == HttpStatus.BAD_REQUEST) {
                // 전이에 필수 입력이 걸려 있는 경우가 여기로 온다. 원문 본문은 노출하지 않는다.
                return new JiraApiException(HttpStatus.BAD_REQUEST,
                        "Jira가 요청을 거부했습니다. 이 상태 변경에는 Jira에서 추가 입력이 필요할 수 있습니다.");
            }
            return new JiraApiException(HttpStatus.BAD_GATEWAY, "Jira 요청이 거부되었습니다.", e);
        }
        if (e instanceof HttpServerErrorException) {
            log.error("Jira 서버 오류: userId={}", userId, e);
            return JiraApiException.unavailable(e);
        }
        log.error("Jira 호출 중 오류: userId={}", userId, e);
        return JiraApiException.unavailable(e);
    }

    /** cloudId를 받아 요청 URI를 조립하는 함수. */
    @FunctionalInterface
    private interface UriFactory {
        URI build(String cloudId, UriBuilder uriBuilder);
    }
}
