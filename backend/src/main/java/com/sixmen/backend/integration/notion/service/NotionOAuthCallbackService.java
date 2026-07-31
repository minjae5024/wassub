package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeException;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;

/** 일회성 OAuth Attempt 검증, token 교환, 암호화 연결 저장 순서를 조율한다. */
public final class NotionOAuthCallbackService {

    private final NotionOAuthAttemptCookieRepository cookieRepository;
    private final NotionTokenClient tokenClient;
    private final NotionConnectionService connectionService;
    private final NotionOAuthCallbackRedirectFactory redirectFactory;
    private final WorkspaceAuthorizationService authorizationService;

    public NotionOAuthCallbackService(
            NotionOAuthAttemptCookieRepository cookieRepository,
            NotionTokenClient tokenClient,
            NotionConnectionService connectionService,
            NotionOAuthCallbackRedirectFactory redirectFactory,
            WorkspaceAuthorizationService authorizationService
    ) {
        this.cookieRepository = Objects.requireNonNull(cookieRepository, "cookieRepository는 필수입니다.");
        this.tokenClient = Objects.requireNonNull(tokenClient, "tokenClient는 필수입니다.");
        this.connectionService = Objects.requireNonNull(connectionService, "connectionService는 필수입니다.");
        this.redirectFactory = Objects.requireNonNull(redirectFactory, "redirectFactory는 필수입니다.");
        this.authorizationService = Objects.requireNonNull(
                authorizationService,
                "authorizationService는 필수입니다."
        );
    }

    /** 쿠키를 먼저 소비한 뒤 state를 검증해야 code나 provider 오류를 신뢰한다. */
    public NotionOAuthCallbackResult handle(
            String code,
            String state,
            String providerError,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        NotionOAuthAttempt attempt = cookieRepository.consume(request, response)
                .orElseThrow(InvalidNotionOAuthCallbackException::new);
        if (!statesMatch(attempt.state(), state)) {
            throw new InvalidNotionOAuthCallbackException();
        }
        authorizationService.requireOwner(attempt.userId(), attempt.workspaceId());
        if (providerError != null && !providerError.isBlank()) {
            return failed(attempt, NotionOAuthCallbackFailureReason.ACCESS_DENIED);
        }
        if (code == null || code.isBlank()) {
            throw new InvalidNotionOAuthCallbackException();
        }

        try {
            NotionTokenExchangeResult tokenResult = tokenClient.exchangeAuthorizationCode(code);
            connectionService.saveOrUpdate(attempt.workspaceId(), tokenResult);
            return new NotionOAuthCallbackResult(redirectFactory.success(attempt.returnPath()));
        } catch (NotionTokenExchangeException exception) {
            return failed(attempt, NotionOAuthCallbackFailureReason.TOKEN_EXCHANGE_FAILED);
        } catch (NotionConnectionSaveException exception) {
            return failed(attempt, NotionOAuthCallbackFailureReason.CONNECTION_SAVE_FAILED);
        }
    }

    /** 문자열 비교 시간으로 state의 일치 접두사 길이가 드러나지 않도록 상수 시간 비교를 사용한다. */
    private boolean statesMatch(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    /** 실패 redirect 생성 규칙을 한 경로로 모아 외부 예외 정보가 섞이지 않게 한다. */
    private NotionOAuthCallbackResult failed(
            NotionOAuthAttempt attempt,
            NotionOAuthCallbackFailureReason reason
    ) {
        return new NotionOAuthCallbackResult(redirectFactory.failure(attempt.returnPath(), reason));
    }
}
