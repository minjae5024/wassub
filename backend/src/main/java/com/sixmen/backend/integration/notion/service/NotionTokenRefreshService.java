package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;
import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.REFRESH_TOKEN;

import com.sixmen.backend.integration.notion.client.NotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshException;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshResult;
import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import java.time.Clock;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;

/** 팀별 연결 잠금 안에서 refresh token 복호화, 갱신, 재암호화를 조율한다. */
public class NotionTokenRefreshService {

    private final NotionConnectionRepository repository;
    private final NotionTokenCipher cipher;
    private final NotionTokenRefreshClient client;
    private final Clock clock;

    public NotionTokenRefreshService(NotionConnectionRepository repository, NotionTokenCipher cipher,
            NotionTokenRefreshClient client, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.cipher = Objects.requireNonNull(cipher, "cipher");
        this.client = Objects.requireNonNull(client, "client");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** 동일 사용자 갱신을 직렬화하고 복구 불가능한 인증 실패만 재인증 상태로 전환한다. */
    @Transactional
    public NotionTokenRefreshOutcome refresh(Long serviceWorkspaceId) {
        requirePositiveServiceWorkspaceId(serviceWorkspaceId);
        NotionConnection connection = repository.findByServiceWorkspaceIdForUpdate(serviceWorkspaceId).orElse(null);
        return refreshLockedConnection(connection);
    }

    /** 실패 암호문이 잠금 후 현재 값과 같을 때만 refresh를 수행해 동시 요청의 중복 갱신을 막는다. */
    @Transactional
    public NotionTokenRefreshOutcome refreshIfUnchanged(
            Long serviceWorkspaceId,
            String rejectedAccessTokenCiphertext
    ) {
        requirePositiveServiceWorkspaceId(serviceWorkspaceId);
        if (rejectedAccessTokenCiphertext == null || rejectedAccessTokenCiphertext.isBlank()) {
            throw new IllegalArgumentException("rejectedAccessTokenCiphertext는 비어 있을 수 없습니다.");
        }

        NotionConnection connection = repository.findByServiceWorkspaceIdForUpdate(serviceWorkspaceId).orElse(null);
        if (connection == null || !connection.isAvailableForUse()) {
            return NotionTokenRefreshOutcome.REAUTH_REQUIRED;
        }
        if (!Objects.equals(connection.getAccessTokenCiphertext(), rejectedAccessTokenCiphertext)) {
            return NotionTokenRefreshOutcome.ALREADY_REFRESHED;
        }
        return refreshLockedConnection(connection);
    }

    /** 잠금 조회가 끝난 연결에 기존 refresh 알고리즘을 한 번만 적용한다. */
    private NotionTokenRefreshOutcome refreshLockedConnection(NotionConnection connection) {
        if (connection == null || !connection.isAvailableForUse()) {
            return NotionTokenRefreshOutcome.REAUTH_REQUIRED;
        }
        String refreshCiphertext = connection.getRefreshTokenCiphertext();
        if (refreshCiphertext == null) {
            return requireReauthentication(connection);
        }
        String refreshToken;
        try {
            refreshToken = cipher.decrypt(refreshCiphertext, REFRESH_TOKEN);
        } catch (IllegalArgumentException exception) {
            return requireReauthentication(connection);
        }
        try {
            NotionTokenRefreshResult result = client.refresh(refreshToken);
            String accessCiphertext = cipher.encrypt(result.accessToken(), ACCESS_TOKEN);
            String rotatedRefreshCiphertext = result.hasRotatedRefreshToken()
                    ? cipher.encrypt(result.refreshToken(), REFRESH_TOKEN)
                    : refreshCiphertext;
            connection.applyRefreshedTokens(
                    result.tokenType(), accessCiphertext, rotatedRefreshCiphertext, clock.instant());
            return NotionTokenRefreshOutcome.REFRESHED;
        } catch (NotionTokenRefreshException exception) {
            if (exception.failure() == NotionTokenRefreshFailure.REAUTHENTICATION_REQUIRED) {
                return requireReauthentication(connection);
            }
            throw exception;
        }
    }

    private NotionTokenRefreshOutcome requireReauthentication(NotionConnection connection) {
        connection.markReauthenticationRequired(clock.instant());
        return NotionTokenRefreshOutcome.REAUTH_REQUIRED;
    }

    private static void requirePositiveServiceWorkspaceId(Long serviceWorkspaceId) {
        if (serviceWorkspaceId == null || serviceWorkspaceId <= 0) {
            throw new IllegalArgumentException("serviceWorkspaceId는 양수여야 합니다.");
        }
    }
}
