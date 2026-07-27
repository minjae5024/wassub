package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.dto.JiraConnectionResponse;
import com.sixmen.backend.integration.jira.dto.JiraFailedWebhookResponse;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jira 연동 상태 조회.
 */
@Service
@RequiredArgsConstructor
public class JiraConnectionService {

    private static final String PROVIDER = "JIRA";
    /** 사용자에게 "재연동이 필요하다"고 알려야 하는 상태. */
    private static final Set<WebhookStatus> FAILED_STATUSES =
            EnumSet.of(WebhookStatus.FAILED, WebhookStatus.EXPIRED);

    private final ExternalOAuthTokenRepository tokenRepository;
    private final JiraConnectionDetailRepository detailRepository;

    @Transactional(readOnly = true)
    public JiraConnectionResponse findConnection(Long userId) {
        return tokenRepository.findByUserIdAndProvider(userId, PROVIDER)
                .map(connection -> JiraConnectionResponse.from(
                        connection, detailRepository.findByOwnerId(userId).orElse(null)))
                .orElseGet(JiraConnectionResponse::disconnected);
    }

    /**
     * <b>본인</b> 연동의 웹훅이 실패·만료 상태인지 조회한다. 정상이면 빈 목록이다.
     *
     * <p><b>상태만으로 전체를 조회하지 않는다.</b> 예전에는 {@code findByWebhookStatusIn}으로
     * 모든 사용자의 ownerId·siteUrl을 반환했고, 이 엔드포인트가 공개 경로에 있어 그대로
     * 노출됐다. 운영 전체를 조망해야 한다면 관리자 인가를 갖춘 별도 엔드포인트로 분리한다.
     *
     * <p>사용자당 Jira 연동은 1건이라 결과는 0 또는 1건이지만, 응답 형태를 바꾸지 않으려고
     * 목록으로 유지한다.
     */
    @Transactional(readOnly = true)
    public List<JiraFailedWebhookResponse> findFailedWebhooks(Long userId) {
        JiraConnectionDetail detail = detailRepository.findByOwnerId(userId).orElse(null);
        if (detail == null || !FAILED_STATUSES.contains(detail.getWebhookStatus())) {
            return List.of();
        }
        return List.of(new JiraFailedWebhookResponse(
                detail.getSiteUrl(),
                detail.getWebhookId(),
                detail.getWebhookExpiresAt(),
                detail.getWebhookStatus()));
    }
}
