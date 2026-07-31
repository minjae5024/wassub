package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.client.NotionOwnerInfo;
import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeException;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeFailure;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttempt;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/** 일회성 쿠키 검증부터 token 교환과 암호화 저장까지 callback 처리 순서를 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionOAuthCallbackServiceTest {

    @Mock private NotionOAuthAttemptCookieRepository cookieRepository;
    @Mock private NotionTokenClient tokenClient;
    @Mock private NotionConnectionService connectionService;
    @Mock private NotionOAuthCallbackRedirectFactory redirectFactory;
    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;

    private NotionOAuthCallbackService service;

    /** callback 조율에 필요한 네 경계만 주입해 HTTP나 DB 없이 처리 순서를 검증한다. */
    @BeforeEach
    void setUp() {
        service = new NotionOAuthCallbackService(
                cookieRepository,
                tokenClient,
                connectionService,
                redirectFactory,
                authorizationService
        );
    }

    /** 신뢰할 Attempt 쿠키가 없으면 redirect하지 않고 400 대상 예외로 중단해야 한다. */
    @Test
    void rejectsCallbackWithoutAttemptCookie() {
        when(cookieRepository.consume(request, response)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.handle("code", "state", null, request, response))
                .isInstanceOf(InvalidNotionOAuthCallbackException.class);
        verify(tokenClient, never()).exchangeAuthorizationCode("code");
    }

    /** callback state가 쿠키 state와 다르면 authorization code를 사용하지 않아야 한다. */
    @Test
    void rejectsMismatchedStateBeforeTokenExchange() {
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));

        assertThatThrownBy(() -> service.handle("code", "other-state", null, request, response))
                .isInstanceOf(InvalidNotionOAuthCallbackException.class);
        verify(tokenClient, never()).exchangeAuthorizationCode("code");
    }

    /** 사용자가 Notion 승인을 거부해도 state 검증 뒤 안전한 실패 redirect를 반환해야 한다. */
    @Test
    void redirectsAccessDeniedAfterStateValidation() {
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));
        URI failure = URI.create("https://app.example.com/settings?notion=failed&reason=ACCESS_DENIED");
        when(redirectFactory.failure("/settings", NotionOAuthCallbackFailureReason.ACCESS_DENIED))
                .thenReturn(failure);

        NotionOAuthCallbackResult result = service.handle(null, "expected-state", "access_denied", request, response);

        assertThat(result.redirectUri()).isEqualTo(failure);
        verify(tokenClient, never()).exchangeAuthorizationCode(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsCallbackWhenStarterIsNoLongerWorkspaceOwner() {
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));
        when(authorizationService.requireOwner(7L, 10L))
                .thenThrow(new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "Workspace OWNER만 관리할 수 있습니다."
                ));

        assertThatThrownBy(() -> service.handle(
                "code", "expected-state", null, request, response
        )).isInstanceOf(BusinessException.class);

        verifyNoInteractions(tokenClient, connectionService);
    }

    /** 정상 callback은 쿠키 소비, token 교환, 암호화 연결 저장 순서를 지켜야 한다. */
    @Test
    void exchangesAndStoresConnectionBeforeSuccessRedirect() {
        NotionTokenExchangeResult tokenResult = tokenResult();
        URI success = URI.create("https://app.example.com/settings?notion=connected");
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));
        when(tokenClient.exchangeAuthorizationCode("code")).thenReturn(tokenResult);
        when(redirectFactory.success("/settings")).thenReturn(success);

        NotionOAuthCallbackResult result = service.handle("code", "expected-state", null, request, response);

        assertThat(result.redirectUri()).isEqualTo(success);
        InOrder order = inOrder(
                cookieRepository,
                authorizationService,
                tokenClient,
                connectionService,
                redirectFactory
        );
        order.verify(cookieRepository).consume(request, response);
        order.verify(authorizationService).requireOwner(7L, 10L);
        order.verify(tokenClient).exchangeAuthorizationCode("code");
        order.verify(connectionService).saveOrUpdate(10L, tokenResult);
        order.verify(redirectFactory).success("/settings");
    }

    /** token 교환 실패는 provider 메시지 대신 고정된 실패 reason redirect로 축약해야 한다. */
    @Test
    void redirectsSafeReasonWhenTokenExchangeFails() {
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));
        when(tokenClient.exchangeAuthorizationCode("code"))
                .thenThrow(new NotionTokenExchangeException(
                        new NotionTokenExchangeFailure(503, "PROVIDER_UNAVAILABLE")));
        URI failure = URI.create("https://app.example.com/settings?notion=failed&reason=TOKEN_EXCHANGE_FAILED");
        when(redirectFactory.failure("/settings", NotionOAuthCallbackFailureReason.TOKEN_EXCHANGE_FAILED))
                .thenReturn(failure);

        assertThat(service.handle("code", "expected-state", null, request, response).redirectUri())
                .isEqualTo(failure);
        verify(connectionService, never()).saveOrUpdate(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    /** 연결 저장 실패는 token 교환 결과를 노출하지 않고 저장 실패 reason으로만 redirect해야 한다. */
    @Test
    void redirectsSafeReasonWhenConnectionSaveFails() {
        NotionTokenExchangeResult tokenResult = tokenResult();
        when(cookieRepository.consume(request, response)).thenReturn(Optional.of(attempt()));
        when(tokenClient.exchangeAuthorizationCode("code")).thenReturn(tokenResult);
        when(connectionService.saveOrUpdate(10L, tokenResult))
                .thenThrow(new NotionConnectionSaveException(new IllegalStateException("database detail")));
        URI failure = URI.create("https://app.example.com/settings?notion=failed&reason=CONNECTION_SAVE_FAILED");
        when(redirectFactory.failure("/settings", NotionOAuthCallbackFailureReason.CONNECTION_SAVE_FAILED))
                .thenReturn(failure);

        assertThat(service.handle("code", "expected-state", null, request, response).redirectUri())
                .isEqualTo(failure);
    }

    /** 테스트에서 사용할 검증 완료 전의 OAuth Attempt 문맥을 만든다. */
    private NotionOAuthAttempt attempt() {
        return new NotionOAuthAttempt("expected-state", 7L, 10L, "/settings",
                Instant.parse("2026-07-22T10:00:00Z"), Instant.parse("2026-07-22T10:05:00Z"));
    }

    /** 저장 흐름에 필요한 필수 provider 결과를 만든다. */
    private NotionTokenExchangeResult tokenResult() {
        return new NotionTokenExchangeResult("access", "bearer", "refresh", "bot", "workspace",
                null, null, new NotionOwnerInfo("user", "owner"), null);
    }
}
