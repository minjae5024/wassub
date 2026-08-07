package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * 동적 웹훅 관리 API({@code /rest/api/3/webhook})의 요청·응답 형태.
 */
public final class JiraWebhookDtos {

    private JiraWebhookDtos() {
    }

    /**
     * 등록 요청.
     *
     * @param url      Jira가 호출할 공인 HTTPS 주소
     * @param webhooks 이벤트·필터 묶음
     */
    public record RegisterRequest(String url, List<WebhookSpec> webhooks) {
    }

    /**
     * @param jqlFilter 이 조건에 맞는 이슈의 이벤트만 발송된다.
     *                  <b>주의</b>: 스프린트·버전 계열 이벤트에는 이 필터가 무시된다
     */
    public record WebhookSpec(List<String> events, String jqlFilter) {
    }

    /**
     * 등록 응답. 성공·실패가 항목별로 나뉘어 온다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RegisterResponse(List<RegisteredWebhook> webhookRegistrationResult) {

        public List<RegisteredWebhook> resultsOrEmpty() {
            return webhookRegistrationResult == null ? List.of() : webhookRegistrationResult;
        }
    }

    /**
     * @param createdWebhookId 성공 시에만 존재
     * @param errors           실패 사유. 존재하면 등록되지 않은 것이다
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RegisteredWebhook(Long createdWebhookId, List<String> errors) {

        public boolean isSuccess() {
            return createdWebhookId != null && (errors == null || errors.isEmpty());
        }
    }

    /** 수명 연장 요청. */
    public record RefreshRequest(List<Long> webhookIds) {
    }

    /**
     * @param expirationDate 연장된 만료 시각 (ISO 8601)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RefreshResponse(String expirationDate) {
    }

    /** 해제 요청. */
    public record DeleteRequest(List<Long> webhookIds) {
    }
}
