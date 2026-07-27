package com.sixmen.backend.integration.jira.dto;

import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import java.time.Instant;

/**
 * 웹훅 등록/갱신이 실패했거나 만료된 <b>본인 연동</b>의 상태 응답.
 *
 * <p><b>{@code userId}를 담지 않는다.</b> 요청자 본인의 것만 반환하므로 중복이고, 사용자 ID를
 * 응답에 실을 이유가 없다(예전에는 전체 사용자의 ownerId를 그대로 내려주고 있었다).
 */
public record JiraFailedWebhookResponse(
        String siteUrl,
        String webhookId,
        Instant webhookExpiresAt,
        WebhookStatus webhookStatus
) {}
