package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.client.JiraWebhookClient;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 동적 웹훅의 등록·갱신 관리. <b>팀(workspace) 단위</b>다.
 *
 * <p>웹훅 상태·토큰은 {@link JiraWorkspaceConnection}에 있고, 토큰이 필요하면
 * {@link JiraWorkspaceConnectionService}로 팀 공유 토큰을 얻는다.
 *
 * <p><b>실패해도 예외를 올리지 않는다.</b> 웹훅은 갱신 지연을 줄이는 강화 장치이고, 없으면 폴백
 * 폴링으로 대시보드가 그대로 동작한다. 기본값은 비활성이며 공인 주소가 설정된 경우에만 동작한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraWebhookRegistry {

    private static final Duration REFRESH_THRESHOLD = Duration.ofDays(7);
    private static final int TOKEN_BYTES = 32;

    private final JiraProperties properties;
    private final JiraWebhookClient webhookClient;
    private final JiraApiClient apiClient;
    private final JiraWorkspaceConnectionService connectionService;
    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final SecureRandom random = new SecureRandom();

    /**
     * 웹훅이 없거나 만료 임박이면 등록/재등록한다(있고 충분히 살아있으면 skip).
     *
     * <p><b>조회 기반 유지(lazy)</b>: OAuth 콜백과 <b>보드 조회 시점</b>에서 호출된다. 활성 사용자는
     * 조회 때 만료 전 갱신되어 끊기지 않고, <b>비활성 사용자는 조회를 안 하므로 갱신되지 않아 Jira
     * 동적 웹훅이 30일 후 스스로 만료</b>된다(고아 웹훅이 안 남는다). 응답을 막지 않도록 비동기다.
     */
    @Async
    @Transactional
    public void registerFor(Long userId) {
        if (!enabled()) {
            log.debug("웹훅이 비활성 상태입니다. 폴링으로 동작합니다. userId={}", userId);
            return;
        }

        Long workspaceId;
        try {
            workspaceId = connectionService.resolveWorkspaceId(userId);
        } catch (RuntimeException e) {
            return; // 워크스페이스/연동 없음
        }
        JiraWorkspaceConnection connection = connectionRepository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null) {
            return;
        }

        // 활성이고 만료 임박이 아니면 그대로 둔다 — 재연동/재조회마다 중복 등록하지 않는다.
        // 만료 임박(threshold 이내)이거나 없으면 아래에서 (옛 것 삭제 후) 재등록한다.
        if (WebhookStatus.ACTIVE == connection.getWebhookStatus()
                && connection.getWebhookId() != null
                && !connection.isWebhookExpiring(Instant.now(), REFRESH_THRESHOLD)) {
            log.debug("웹훅이 아직 충분히 살아 있어 재등록을 건너뜁니다. workspaceId={}", workspaceId);
            return;
        }

        // 연동한 팀의 실제 프로젝트로 좁힌다. 프로젝트 키는 워크스페이스마다 달라 하드코딩할 수 없다.
        // 못 구하면(보드 없음·조회 실패) 등록을 건너뛴다 — 폴링 폴백으로 대시보드는 계속 동작한다.
        String jqlFilter = projectScopedJql(userId);
        if (jqlFilter == null) {
            log.warn("웹훅을 좁힐 Jira 프로젝트를 찾지 못해 등록을 건너뜁니다. 폴링으로 동작합니다. workspaceId={}", workspaceId);
            return;
        }

        connection.assignWebhookTokenIfAbsent(newToken());
        JiraAccessContext context = connectionService.accessContextForWorkspace(workspaceId);

        // 실패·만료로 남은 옛 웹훅이 있으면 먼저 삭제해 Jira에 고아 웹훅을 남기지 않는다.
        deleteStaleWebhook(context, connection);

        Long webhookId = webhookClient.register(
                context,
                properties.webhookUrl(connection.getWebhookToken()),
                properties.webhook().events(),
                jqlFilter);

        if (webhookId == null) {
            connection.changeWebhook(null, null, WebhookStatus.FAILED);
            log.warn("Jira 웹훅 등록에 실패했습니다. 폴링으로 계속 동작합니다. workspaceId={}", workspaceId);
            return;
        }

        // 등록 응답에 만료 시각이 없으므로 문서상 수명(30일)으로 추정하고, 갱신 시 실제 값으로 덮는다.
        connection.changeWebhook(String.valueOf(webhookId),
                Instant.now().plus(Duration.ofDays(30)), WebhookStatus.ACTIVE);
        log.info("Jira 웹훅 등록 완료: workspaceId={}, webhookId={}", workspaceId, webhookId);
    }

    /**
     * 등록할 웹훅의 JQL 필터. 연동한 팀의 보드가 속한 프로젝트로 좁힌다({@code project IN (...)}).
     *
     * <p>동적 웹훅 JQL은 지원 필드가 제한적이라 {@code created}·{@code updated}·함수 등을 못 쓴다
     * ("Clause created is unsupported"). {@code project}는 지원되므로, 요청 사용자의 토큰으로 보드를 조회해
     * projectKey를 모아 조립한다. 프로젝트 키는 워크스페이스마다 달라 하드코딩할 수 없다. 하나도 못 구하면
     * {@code null}을 반환해 등록을 건너뛰게 한다.
     */
    private String projectScopedJql(Long userId) {
        List<String> projectKeys;
        try {
            projectKeys = apiClient.boards(userId).boardsOrEmpty().stream()
                    .map(board -> board.location() == null ? null : board.location().projectKey())
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
        } catch (RuntimeException e) {
            log.warn("웹훅 등록용 프로젝트 조회에 실패했습니다. 폴링으로 동작합니다.", e);
            return null;
        }
        if (projectKeys.isEmpty()) {
            return null;
        }
        // projectKey는 Jira가 발급한 대문자 영숫자 키라 JQL 주입 위험이 없다. 그래도 따옴표로 감싼다.
        String joined = projectKeys.stream()
                .map(key -> "\"" + key + "\"")
                .collect(Collectors.joining(", "));
        return "project IN (" + joined + ")";
    }

    /** 실패·만료로 남은 옛 웹훅을 Jira에서 삭제한다. 실패해도 등록은 계속한다(고아를 남길 뿐). */
    private void deleteStaleWebhook(JiraAccessContext context, JiraWorkspaceConnection connection) {
        Long staleId = parseWebhookId(connection.getWebhookId());
        if (staleId == null) {
            return;
        }
        try {
            webhookClient.delete(context, staleId);
        } catch (RuntimeException e) {
            log.debug("옛 Jira 웹훅 삭제 실패(무시하고 진행): id={}", staleId);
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
}
