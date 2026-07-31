package com.sixmen.backend.integration.notion.service;

import static com.sixmen.backend.integration.notion.security.NotionTokenPurpose.ACCESS_TOKEN;

import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import java.util.Objects;

/** 활성 Notion 연결의 access token을 복호화해 한 조회 시점의 안전한 snapshot으로 제공한다. */
public final class NotionAccessTokenService {

    private final NotionConnectionRepository repository;
    private final NotionTokenCipher cipher;

    public NotionAccessTokenService(NotionConnectionRepository repository, NotionTokenCipher cipher) {
        this.repository = Objects.requireNonNull(repository, "repository는 필수입니다.");
        this.cipher = Objects.requireNonNull(cipher, "cipher는 필수입니다.");
    }

    /** 일반 조회로 활성 연결을 확인하고 ACCESS_TOKEN 목적에 결합된 평문만 복원한다. */
    public NotionAccessTokenSnapshot load(Long serviceWorkspaceId) {
        requirePositiveServiceWorkspaceId(serviceWorkspaceId);
        NotionConnection connection = repository.findByServiceWorkspaceId(serviceWorkspaceId)
                .orElseThrow(NotionConnectionUnavailableException::new);
        if (!connection.isAvailableForUse()) {
            throw new NotionConnectionUnavailableException();
        }

        String accessTokenCiphertext = connection.getAccessTokenCiphertext();
        try {
            String accessToken = cipher.decrypt(accessTokenCiphertext, ACCESS_TOKEN);
            return new NotionAccessTokenSnapshot(accessToken, accessTokenCiphertext);
        } catch (IllegalArgumentException exception) {
            throw new NotionConnectionUnavailableException();
        }
    }

    private static void requirePositiveServiceWorkspaceId(Long serviceWorkspaceId) {
        if (serviceWorkspaceId == null || serviceWorkspaceId <= 0) {
            throw new IllegalArgumentException("serviceWorkspaceId는 양수여야 합니다.");
        }
    }
}
