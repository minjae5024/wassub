package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.client.JenkinsClient;
import com.sixmen.backend.integration.jenkins.client.JenkinsSetupResult;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectionResponse;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.domain.JenkinsConnectionStatus;
import com.sixmen.backend.integration.jenkins.exception.JenkinsApiException;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.jenkins.repository.JenkinsJobInjectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.workspace.service.WorkspaceToolContextService;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jenkins 연동 등록·조회·해제.
 *
 * <p>외부 API 호출은 {@link JenkinsClient}에 위임하고, 이 서비스는 DB 상태 관리와
 * 흐름 조율만 담당한다.
 *
 * <p>클래스 레벨 {@code @Transactional(readOnly = true)}를 기본으로 두고 CUD 메서드에만
 * {@code @Transactional}을 개별 지정한다({@code code.md} §2). {@code GitLabAccessTokenService.rotate()}와
 * 같은 패턴이다 — 그 메서드도 외부 API 호출(PAT rotate)을 트랜잭션 안에서 그대로 한다. 외부 호출이
 * DB 커넥션을 오래 붙잡는 트레이드오프는 감수한다 — Jenkins 쪽 지연은
 * {@link com.sixmen.backend.integration.jenkins.config.JenkinsRestClientConfig}의 타임아웃으로 상한을 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsConnectionService {

    /** Jenkins Credential ID 접두사. 실행 환경·workspaceId와 조합해 유일하게 만든다. */
    private static final String CREDENTIAL_ID_PREFIX = "ssafy-dashboard-";

    /** 프로파일이 지정되지 않은 로컬 실행에서 쓰는 환경 식별자. */
    private static final String DEFAULT_PROFILE = "local";

    private final JenkinsConnectionRepository repository;
    private final JenkinsJobInjectionRepository injectionRepository;
    private final JenkinsClient jenkinsClient;
    private final OAuthTokenCipher cipher;
    private final WorkspaceToolContextService toolContextService;
    private final JenkinsWebhookUrlFactory webhookUrlFactory;
    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 실행 환경 식별자. Credential ID에 넣어 dev·prod가 같은 Jenkins를 쓸 때 충돌을 막는다
     * (ADR-0012). 배포에서는 compose가 {@code SPRING_PROFILES_ACTIVE}로 주입한다.
     */
    @Value("${spring.profiles.active:" + DEFAULT_PROFILE + "}")
    private String activeProfile;

    /**
     * Jenkins 연동을 등록한다.
     *
     * <ol>
     *   <li>호출자가 OWNER인지 검증</li>
     *   <li>연결 유효성 검증</li>
     *   <li>Notification 플러그인 설치 여부 확인 → 미설치 시 Groovy로 설치</li>
     *   <li>Webhook Secret 생성 → Jenkins Credentials API로 등록</li>
     *   <li>DB 저장 (기존 연동이 있으면 갱신)</li>
     * </ol>
     *
     * @param userId      호출자 ID. OWNER여야 한다
     * @param workspaceId 워크스페이스 ID
     * @param request     {jenkinsUrl, username, apiKey}
     * @return 연동 결과 (API Key 미포함)
     */
    @Transactional
    public JenkinsConnectionResponse connect(
            Long userId, Long workspaceId, JenkinsConnectRequest request) {
        // Why: Jenkins admin API Key는 워크스페이스 공용 특권 자격증명이다. 등록·교체는 OWNER만 한다.
        toolContextService.requireOwner(userId, workspaceId);

        String url = normalizeAndValidateUrl(request.jenkinsUrl());
        String username = request.username();
        String apiKey = request.apiKey();

        // ① 수신 URL 조립 — 설정 누락은 Jenkins를 건드리기 전에 실패시킨다.
        // Why: Credential에는 secret이 아니라 토큰이 포함된 수신 URL 전체를 담는다(ADR-0010 결정 2).
        // Notification 플러그인이 Authorization 헤더를 보낼 수 없어 URL 경로로 검증하기 때문이다.
        // webhookSecret은 여기서는 평문이다 — Jenkins Credential에는 평문 그대로 담긴 URL을 등록해야
        // Jenkins가 실제로 호출할 수 있다. DB에는 아래 ④에서 암호화해 저장한다.
        String webhookSecret = generateWebhookSecret();
        String credentialId = buildCredentialId(workspaceId);
        String webhookUrl = webhookUrlFactory.create(workspaceId, webhookSecret);

        // ② 연결 검증
        jenkinsClient.validateConnection(url, username, apiKey);

        // ③ setup 스크립트 실행 — 플러그인 보장 + Credential upsert를 한 번에
        JenkinsSetupResult setup = jenkinsClient.setup(url, username, apiKey, credentialId, webhookUrl);
        log.info("Jenkins setup for workspace {}: plugin={}, credential={}",
                workspaceId, setup.pluginAction(), setup.credentialAction());

        // Why: 동적 설치 직후에는 플러그인이 아직 활성이 아닐 수 있다. 그때는 PENDING_PLUGIN으로
        // 두고 사용자가 /connection으로 재확인하도록 한다.
        JenkinsConnectionStatus status = setup.pluginActive()
                ? JenkinsConnectionStatus.ACTIVE
                : JenkinsConnectionStatus.PENDING_PLUGIN;

        // ④ DB 저장 (재연동 시 기존 레코드 갱신)
        // Why: webhook_secret도 encryptedApiKey와 같은 이유로 평문 저장하지 않는다(ADR-0010 결정 9).
        String encryptedApiKey = cipher.encrypt(apiKey);
        String encryptedWebhookSecret = cipher.encrypt(webhookSecret);
        JenkinsConnection connection = repository.findByWorkspaceId(workspaceId)
                .orElse(null);
        if (connection == null) {
            connection = JenkinsConnection.builder()
                    .workspaceId(workspaceId)
                    .jenkinsUrl(url)
                    .jenkinsUsername(username)
                    .encryptedApiKey(encryptedApiKey)
                    .webhookSecret(encryptedWebhookSecret)
                    .jenkinsCredentialId(credentialId)
                    .connectionStatus(status)
                    .build();
        } else {
            connection.reconnect(url, username, encryptedApiKey, encryptedWebhookSecret, credentialId, status);
        }
        connection = repository.save(connection);

        return JenkinsConnectionResponse.from(connection);
    }

    /**
     * 연동 상태를 조회한다. 상태가 PENDING_PLUGIN이면 플러그인 설치 완료 여부를 재확인해 갱신한다.
     *
     * <p>조회는 워크스페이스 멤버 전원에게 허용한다 — 팀원이 CI 연동 상태를 확인해야 한다.
     */
    @Transactional
    public JenkinsConnectionResponse getConnection(Long userId, Long workspaceId) {
        toolContextService.requireMember(userId, workspaceId);

        JenkinsConnection connection = repository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null) {
            return JenkinsConnectionResponse.disconnected();
        }

        // PENDING_PLUGIN 상태에서는 플러그인 설치 완료 여부를 재확인한다.
        if (connection.getConnectionStatus() == JenkinsConnectionStatus.PENDING_PLUGIN) {
            String apiKey = cipher.decrypt(connection.getEncryptedApiKey());
            boolean installed = jenkinsClient.isNotificationPluginInstalled(
                    connection.getJenkinsUrl(), connection.getJenkinsUsername(), apiKey);
            if (installed) {
                connection.activate();
                connection = repository.save(connection);
                log.info("Jenkins notification plugin confirmed active for workspace {}", workspaceId);
            }
        }

        return JenkinsConnectionResponse.from(connection);
    }

    /**
     * Jenkins 연동을 해제한다. DB 레코드만 삭제하며 Jenkins 쪽 Credential은 삭제하지 않는다.
     *
     * <p>Why: Jenkins Credential 원격 삭제는 추가 API 호출과 실패 처리가 필요하다.
     * MVP 단계에서는 단순하게 DB만 삭제하고, 필요 시 사용자가 직접 Jenkins에서 삭제하도록 안내한다.
     */
    @Transactional
    public void disconnect(Long userId, Long workspaceId) {
        toolContextService.requireOwner(userId, workspaceId);
        // Why: 주입 기록을 남기면 재연동 후 "DB에는 주입됨, Jenkins에는 없음"으로 시작한다.
        // 그 상태에서도 재주입은 되지만(실제 상태와 대조하므로), 사용자에게는 해제하지 않은 job이
        // 남아 있는 것처럼 보인다. Jenkins 쪽 엔드포인트는 연동 해제로 지워지지 않으므로
        // 사용자가 먼저 /jobs/remove를 호출하는 것이 정상 경로다.
        injectionRepository.deleteByWorkspaceId(workspaceId);
        repository.deleteByWorkspaceId(workspaceId);
    }

    // ── 내부 유틸리티 ──────────────────────────────────────────────────────────

    /**
     * 사용자가 준 Jenkins URL을 검증하고 끝의 슬래시를 제거한다.
     *
     * <p>이 URL은 우리 서버가 자격증명을 들고 직접 호출하는 대상이므로 최소한의 SSRF 방어를 한다.
     *
     * <p><b>사설망을 막지 않는 이유</b>: Self-hosted Jenkins는 사설망이나
     * {@code host.docker.internal}에 있는 것이 정상이다. 사설 IP 전체를 차단하면 정상 사용이
     * 깨진다. 그래서 확실히 Jenkins가 아닌 대상(클라우드 메타데이터)과 http(s) 아닌 스킴만 막는다.
     *
     * <p>완전한 SSRF 방어가 아니다 — 호스트명이 메타데이터 IP로 해석되는 경우는 잡지 못한다.
     * 실질적인 피해 축소는 응답 본문을 호출자에게 돌려주지 않는 것으로 한다
     * ({@code JenkinsApiException.scriptFailed} 주석 참고).
     */
    private String normalizeAndValidateUrl(String rawUrl) {
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException exception) {
            throw JenkinsApiException.invalidUrl("URL 형식을 해석할 수 없습니다.");
        }

        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw JenkinsApiException.invalidUrl("http 또는 https만 사용할 수 있습니다.");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw JenkinsApiException.invalidUrl("호스트가 없습니다.");
        }
        if (isCloudMetadataHost(host)) {
            log.warn("Jenkins 연동 요청이 클라우드 메타데이터 주소를 가리킴: host={}", host);
            throw JenkinsApiException.invalidUrl("허용되지 않는 호스트입니다.");
        }

        return stripTrailingSlash(uri.toString());
    }

    /** 링크로컬(169.254.0.0/16)과 알려진 메타데이터 호스트명. Jenkins가 있을 수 없는 주소다. */
    private boolean isCloudMetadataHost(String host) {
        String normalized = host.toLowerCase();
        return normalized.startsWith("169.254.")
                || normalized.equals("metadata.google.internal")
                || normalized.equals("metadata");
    }

    /**
     * Jenkins Credential ID를 만든다 — {@code ssafy-dashboard-{환경}-{workspaceId}}.
     *
     * <p>Why: 환경 식별자가 없으면 dev와 prod가 같은 Jenkins를 쓸 때 같은 ID를 놓고 서로
     * 덮어쓴다. 두 환경의 DB 스키마가 분리돼 워크스페이스 ID 시퀀스가 독립이므로 1번 워크스페이스가
     * 양쪽에 존재하기 때문이다(ADR-0012).
     *
     * <p>이미 저장된 연동은 자기 레코드의 ID를 계속 쓴다. 이 메서드는 연동 시점에만 호출되므로
     * 새 형식은 재연동한 워크스페이스부터 적용된다.
     */
    private String buildCredentialId(Long workspaceId) {
        return CREDENTIAL_ID_PREFIX + normalizedProfile() + "-" + workspaceId;
    }

    /**
     * 프로파일 값을 Credential ID에 넣을 수 있는 형태로 정리한다.
     *
     * <p>프로파일이 여럿이면({@code dev,local}) 첫 번째만 쓰고, Jenkins Credential ID로 안전한
     * 문자만 남긴다. 결과가 비면 {@link #DEFAULT_PROFILE}로 떨어진다.
     */
    private String normalizedProfile() {
        if (activeProfile == null || activeProfile.isBlank()) {
            return DEFAULT_PROFILE;
        }
        String sanitized = activeProfile.split(",")[0].trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]", "");
        return sanitized.isBlank() ? DEFAULT_PROFILE : sanitized;
    }

    /** 32바이트 랜덤 Webhook 검증 토큰을 생성한다. */
    private String generateWebhookSecret() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 우리 서버의 설정값이므로 검증 없이 슬래시만 정리한다. */
    private String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
