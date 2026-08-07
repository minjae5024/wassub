package com.sixmen.backend.integration.jira.client;

import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.DeleteRequest;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.RefreshRequest;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.RefreshResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.RegisterRequest;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.RegisterResponse;
import com.sixmen.backend.integration.jira.client.dto.JiraWebhookDtos.WebhookSpec;
import com.sixmen.backend.integration.jira.service.JiraAccessContext;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 동적 웹훅 관리 API 호출. ({@code /rest/api/3/webhook})
 *
 * <p>필요 스코프: {@code read:jira-work} + {@code manage:jira-webhook}
 *
 * <p>이 클래스는 <b>호출만</b> 하고 실패를 예외로 올리지 않는다. 웹훅은 있으면 좋은 강화 장치일
 * 뿐이고, 실패해도 폴백 폴링으로 대시보드가 동작해야 하기 때문이다. 판단은
 * {@link com.sixmen.backend.integration.jira.service.JiraWebhookRegistry}가 한다.
 */
@Slf4j
@Component
public class JiraWebhookClient {

    private final RestClient restClient;

    public JiraWebhookClient(@Qualifier("jiraApiRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * 웹훅을 등록한다.
     *
     * @return 등록된 webhookId. 실패하면 {@code null}
     */
    public Long register(JiraAccessContext context, String url, List<String> events, String jqlFilter) {
        RegisterRequest request = new RegisterRequest(url, List.of(new WebhookSpec(events, jqlFilter)));
        try {
            RegisterResponse response = restClient.post()
                    .uri(path(context, ""))
                    .header("Authorization", "Bearer " + context.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(RegisterResponse.class);

            if (response == null || response.resultsOrEmpty().isEmpty()) {
                log.warn("Jira 웹훅 등록 응답이 비어 있습니다.");
                return null;
            }
            var result = response.resultsOrEmpty().getFirst();
            if (!result.isSuccess()) {
                // URL이 공인 HTTPS가 아니거나 스코프가 없으면 여기로 온다.
                log.warn("Jira 웹훅 등록 실패: errors={}", result.errors());
                return null;
            }
            return result.createdWebhookId();
        } catch (Exception e) {
            log.warn("Jira 웹훅 등록 중 오류가 발생했습니다. 폴링으로 계속 동작합니다.", e);
            return null;
        }
    }

    /**
     * 웹훅 수명을 연장한다. 등록 후 30일이면 만료되므로 주기적으로 호출해야 한다.
     *
     * @return 연장된 만료 시각 문자열. 실패하면 {@code null}
     */
    public String refresh(JiraAccessContext context, Long webhookId) {
        try {
            RefreshResponse response = restClient.put()
                    .uri(path(context, "/refresh"))
                    .header("Authorization", "Bearer " + context.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(new RefreshRequest(List.of(webhookId)))
                    .retrieve()
                    .body(RefreshResponse.class);

            return response == null ? null : response.expirationDate();
        } catch (Exception e) {
            log.warn("Jira 웹훅 갱신에 실패했습니다: webhookId={}", webhookId, e);
            return null;
        }
    }

    /**
     * 웹훅을 해제한다. 실패해도 예외를 올리지 않는다(연동 해제를 막으면 안 된다).
     */
    public void delete(JiraAccessContext context, Long webhookId) {
        try {
            restClient.method(org.springframework.http.HttpMethod.DELETE)
                    .uri(path(context, ""))
                    .header("Authorization", "Bearer " + context.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new DeleteRequest(List.of(webhookId)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Jira 웹훅 해제에 실패했습니다: webhookId={}", webhookId, e);
        }
    }

    private String path(JiraAccessContext context, String suffix) {
        return "/ex/jira/" + context.cloudId() + "/rest/api/3/webhook" + suffix;
    }
}
