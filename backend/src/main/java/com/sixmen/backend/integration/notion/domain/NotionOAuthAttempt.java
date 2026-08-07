package com.sixmen.backend.integration.notion.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Notion OAuth 시작부터 callback까지 유지해야 하는 사용자 문맥과 만료 시각을 표현한다.
 *
 * 보안 주의:
 * state는 callback 검증에 쓰이는 일회성 값이므로 문자열 표현에 원문을 노출하지 않는다.
 */
public record NotionOAuthAttempt(
        String state,
        long userId,
        long workspaceId,
        String returnPath,
        Instant createdAt,
        Instant expiresAt
) {

    /** 생성 이후 바뀌면 안 되는 OAuth 시도 값과 시간 순서를 검증한다. */
    public NotionOAuthAttempt {
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("state는 비어 있을 수 없습니다.");
        }
        if (userId <= 0) {
            throw new IllegalArgumentException("userId는 양수여야 합니다.");
        }
        if (workspaceId <= 0) {
            throw new IllegalArgumentException("workspaceId는 양수여야 합니다.");
        }
        if (returnPath == null || returnPath.isBlank()) {
            throw new IllegalArgumentException("returnPath는 비어 있을 수 없습니다.");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("expiresAt은 createdAt보다 뒤여야 합니다.");
        }
    }

    /** 현재 시각이 만료 시각과 같거나 이후인지 판단한다. */
    public boolean isExpired(Instant now) {
        Objects.requireNonNull(now, "now");
        return !now.isBefore(expiresAt);
    }

    /** state를 마스킹한 안전한 문자열 표현을 반환한다. */
    @Override
    public String toString() {
        return "NotionOAuthAttempt[state=***, userId=" + userId
                + ", workspaceId=" + workspaceId
                + ", returnPath=" + returnPath
                + ", createdAt=" + createdAt
                + ", expiresAt=" + expiresAt + "]";
    }
}
