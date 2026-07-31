package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.integration.oauth.OAuthTokenException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Jenkins Notification 플러그인에서 보내는 빌드 이벤트 수신 처리.
 *
 * <p>현재는 수신 검증과 로깅만 한다. 빌드 결과 저장·알림 전파는 추후 구현한다
 * ({@code docs/decisions-later.md} 참조).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JenkinsWebhookService {

    private final JenkinsConnectionRepository repository;
    private final OAuthTokenCipher cipher;

    /**
     * 빌드 이벤트를 수신하고 경로의 토큰으로 발신자를 검증한다.
     *
     * @param workspaceId   경로 변수로 받은 워크스페이스 ID
     * @param receivedToken 경로 마지막 세그먼트의 토큰. Jenkins Credential에 저장된 URL에서 온다
     * @param payload       Jenkins 빌드 이벤트 JSON 페이로드
     * @throws ResponseStatusException 401 — 연동이 없거나 토큰 불일치
     */
    public void receive(Long workspaceId, String receivedToken, String payload) {
        JenkinsConnection connection = repository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null) {
            // Why: 연동이 없으면 404가 아닌 401로 응답한다.
            // 워크스페이스 존재 여부가 공개 경로를 통해 누출되는 것을 막기 위함이다.
            log.warn("Jenkins webhook received for unknown workspace {}", workspaceId);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook token.");
        }

        String rejectionReason = rejectionReason(receivedToken, connection.getWebhookSecret());
        if (rejectionReason != null) {
            // Why: 응답은 원인을 구분하지 않고 항상 동일한 401을 돌려준다(발신자에게 힌트를 주지 않는다).
            // 원인은 로그에만 남긴다 — 연동 설정 중 거부 이유를 알 수 없으면 디버깅이 불가능하다.
            log.warn("Jenkins webhook rejected for workspace {}: {}", workspaceId, rejectionReason);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook token.");
        }

        log.info("Jenkins build event received for workspace {}: {}", workspaceId, payload);
        // TODO: 빌드 결과 파싱 및 저장 — 추후 구현
    }

    /**
     * 경로에서 받은 토큰을 DB에 암호화 저장된 secret과 비교한다.
     *
     * <p>secret은 {@link OAuthTokenCipher}로 암호화돼 있어 복호화한 뒤 비교한다. AES-GCM은
     * 암호화마다 IV가 달라 같은 평문도 암호문이 매번 다르므로, 암호문끼리는 비교할 수 없다.
     * 복호화한 평문끼리 비교는 타이밍 공격 방지를 위해 {@link MessageDigest#isEqual}을 사용한다.
     *
     * @return 거부 사유. 유효하면 {@code null}
     */
    private String rejectionReason(String receivedToken, String encryptedExpectedSecret) {
        if (receivedToken == null || receivedToken.isBlank()) {
            return "경로에 토큰이 없음";
        }
        String expectedSecret;
        try {
            expectedSecret = cipher.decrypt(encryptedExpectedSecret);
        } catch (OAuthTokenException exception) {
            // Why: 저장된 secret을 복호화할 수 없으면(키 교체 등) 비교 자체가 불가능하다.
            // 다른 거부 사유와 마찬가지로 401로만 응답하고, 원인은 로그에만 남긴다.
            log.warn("Jenkins webhook secret 복호화 실패", exception);
            return "저장된 secret을 복호화할 수 없음";
        }
        byte[] receivedBytes = receivedToken.getBytes(StandardCharsets.UTF_8);
        byte[] expectedBytes = expectedSecret.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(receivedBytes, expectedBytes)) {
            return "경로 토큰이 등록된 secret과 다름";
        }
        return null;
    }
}
