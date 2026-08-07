package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.client.NotionAuthorizationUrlFactory;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttemptFactory;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.Objects;

/** OAuth 시도 생성, 승인 URL 구성과 암호화 쿠키 저장 순서를 조정한다. */
public final class NotionOAuthStartService {

    private final NotionOAuthAttemptFactory attemptFactory;
    private final NotionAuthorizationUrlFactory authorizationUrlFactory;
    private final NotionOAuthAttemptCookieRepository attemptCookieRepository;

    /** 각 단계의 책임을 가진 Factory와 Repository를 주입받는다. */
    public NotionOAuthStartService(
            NotionOAuthAttemptFactory attemptFactory,
            NotionAuthorizationUrlFactory authorizationUrlFactory,
            NotionOAuthAttemptCookieRepository attemptCookieRepository
    ) {
        this.attemptFactory = Objects.requireNonNull(attemptFactory, "attemptFactory");
        this.authorizationUrlFactory = Objects.requireNonNull(authorizationUrlFactory, "authorizationUrlFactory");
        this.attemptCookieRepository = Objects.requireNonNull(attemptCookieRepository, "attemptCookieRepository");
    }

    /**
     * 인증된 사용자 식별자와 복귀 경로로 Notion OAuth 시작 정보를 만든다.
     *
     * 처리 흐름:
     * 1. 사용자 ID와 returnPath를 검증하며 OAuth Attempt를 생성한다.
     * 2. Attempt의 state로 Notion 승인 URL을 생성한다.
     * 3. 같은 Attempt를 암호화 쿠키에 저장한다.
     * 4. 승인 URL과 Attempt 만료 시각을 반환한다.
     *
     * 처리 순서 주의:
     * Attempt 생성 또는 승인 URL 생성이 실패하면 쿠키가 발급되지 않도록 저장은 마지막에 실행한다.
     */
    public NotionOAuthStartResult start(
            long userId,
            long workspaceId,
            String returnPath,
            HttpServletResponse response
    ) {
        Objects.requireNonNull(response, "response");
        NotionOAuthAttempt attempt = attemptFactory.create(userId, workspaceId, returnPath);
        URI authorizationUrl = authorizationUrlFactory.create(attempt.state());
        attemptCookieRepository.save(attempt, response);
        return new NotionOAuthStartResult(authorizationUrl, attempt.expiresAt());
    }
}
