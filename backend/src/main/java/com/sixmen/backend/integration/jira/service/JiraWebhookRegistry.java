package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraWebhookClient;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 동적 웹훅의 등록·갱신 관리.
 *
 * <p><b>실패해도 예외를 올리지 않는다.</b> 웹훅은 갱신 지연을 줄이는 강화 장치이고, 없으면 폴백
 * 폴링으로 대시보드가 그대로 동작한다. 등록 실패가 연동 자체를 막으면 안 된다.
 *
 * <p>기본값은 비활성이며, {@code app.integration.jira.webhook.enabled}가 true이고 공인 주소가
 * 설정된 경우에만 동작한다.
 *
 * <p>웹훅 상태는 Jira 전용이라 {@link JiraConnectionDetail}에 있다. 토큰은 공통 연동에 있으므로
 * 토큰이 필요할 때는 {@code ownerId}로 {@link JiraTokenService}를 호출한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraWebhookRegistry {

    /** 만료 며칠 전부터 갱신할지. Jira 동적 웹훅의 수명은 등록 후 30일이다. */
    private static final Duration REFRESH_THRESHOLD = Duration.ofDays(7);
    private static final int TOKEN_BYTES = 32;

    private final JiraProperties properties;
    private final JiraWebhookClient webhookClient;
    private final JiraTokenService tokenService;
    private final JiraConnectionDetailRepository detailRepository;
    private final SecureRandom random = new SecureRandom();

    /**
     * 연동 직후 웹훅을 등록한다.
     *
     * <p>OAuth 콜백 트랜잭션과 분리해 호출한다 — 등록이 느리거나 실패해도 연동 저장은 이미
     * 끝나 있어야 하기 때문이다.
     */
    @Transactional
    public void registerFor(Long userId) {
        if (!enabled()) {
            log.debug("웹훅이 비활성 상태입니다. 폴링으로 동작합니다. userId={}", userId);
            return;
        }

        JiraConnectionDetail detail = detailRepository.findByOwnerId(userId).orElse(null);
        if (detail == null) {
            return;
        }

        detail.assignWebhookTokenIfAbsent(newToken());
        JiraAccessContext context = tokenService.accessContext(userId);

        Long webhookId = webhookClient.register(
                context,
                properties.webhookUrl(detail.getWebhookToken()),
                properties.webhook().events(),
                // 필터 없음 = 연동 계정이 볼 수 있는 모든 이슈의 이벤트를 받는다. 팀 프로젝트로 좁히려면
                // 프로젝트 키를 저장할 곳이 먼저 필요하다(현재 JiraConnectionDetail에 없다).
                "");

        if (webhookId == null) {
            detail.changeWebhook(null, null, WebhookStatus.FAILED);
            log.warn("Jira 웹훅 등록에 실패했습니다. 폴링으로 계속 동작합니다. userId={}", userId);
            return;
        }

        // 등록 응답에 만료 시각이 없으므로 문서상 수명(30일)으로 추정해 두고, 갱신 시 실제 값으로 덮는다.
        detail.changeWebhook(String.valueOf(webhookId),
                Instant.now().plus(Duration.ofDays(30)), WebhookStatus.ACTIVE);
        log.info("Jira 웹훅 등록 완료: userId={}, webhookId={}", userId, webhookId);
    }

    /**
     * 만료가 임박한 웹훅을 연장한다. 스케줄러가 하루 1회 호출한다.
     *
     * <p>갱신을 놓치면 웹훅이 <b>조용히</b> 끊기고, 화면은 폴링 주기만큼 느려질 뿐 오류가 나지
     * 않아 알아채기 어렵다.
     */
    @Transactional
    public void refreshExpiring() {
        if (!enabled()) {
            return;
        }

        Instant now = Instant.now();
        List<JiraConnectionDetail> targets = detailRepository.findByWebhookStatus(WebhookStatus.ACTIVE);

        for (JiraConnectionDetail detail : targets) {
            if (!detail.isWebhookExpiring(now, REFRESH_THRESHOLD)) {
                continue;
            }
            refreshOne(detail);
        }
    }

    private void refreshOne(JiraConnectionDetail detail) {
        Long webhookId = parseWebhookId(detail.getWebhookId());
        if (webhookId == null) {
            return;
        }

        Long ownerId = detail.getOwnerId();
        try {
            JiraAccessContext context = tokenService.accessContext(ownerId);
            String expirationDate = webhookClient.refresh(context, webhookId);

            if (expirationDate == null) {
                detail.changeWebhookStatus(WebhookStatus.EXPIRED);
                log.warn("Jira 웹훅 갱신에 실패했습니다. 다음 연동 때 재등록됩니다. ownerId={}", ownerId);
                return;
            }

            detail.changeWebhook(detail.getWebhookId(),
                    parseExpiration(expirationDate), WebhookStatus.ACTIVE);
            log.info("Jira 웹훅 갱신 완료: ownerId={}, 만료={}", ownerId, expirationDate);
        } catch (RuntimeException e) {
            // 토큰이 끊긴 연동은 갱신할 수 없다. 다른 연동 처리를 막지 않는다.
            log.warn("Jira 웹훅 갱신 중 오류: ownerId={}", ownerId, e);
            detail.changeWebhookStatus(WebhookStatus.EXPIRED);
        }
    }

    private boolean enabled() {
        if (!properties.webhookEnabled()) {
            return false;
        }
        String baseUrl = properties.webhook().publicBaseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            log.warn("웹훅이 활성이지만 public-base-url이 비어 있어 등록을 건너뜁니다.");
            return false;
        }
        return true;
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Long parseWebhookId(String webhookId) {
        try {
            return webhookId == null ? null : Long.valueOf(webhookId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Instant parseExpiration(String expirationDate) {
        try {
            return OffsetDateTime.parse(expirationDate).toInstant();
        } catch (DateTimeParseException e) {
            log.warn("웹훅 만료 시각을 해석하지 못해 30일로 추정합니다: {}", expirationDate);
            return Instant.now().plus(Duration.ofDays(30));
        }
    }
}
