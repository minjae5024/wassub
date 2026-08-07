package com.sixmen.backend.integration.jira.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.dto.JiraOAuthAuthorizeResponse;
import com.sixmen.backend.integration.jira.service.JiraOAuthService;
import com.sixmen.backend.integration.jira.service.JiraWebhookRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jira OAuth 3LO 연동 엔드포인트.
 *
 * <p>authorize는 JWT 인증을 받아 Atlassian 동의 화면 URL을 JSON으로 반환한다.
 * 프론트는 fetch로 이 URL을 받아 {@code window.location.href}로 이동한다.
 * callback은 Atlassian이 브라우저를 이동시키므로 302 리다이렉트로 처리한다.
 */
@Slf4j
@Tag(name = "Jira 연동")
@RestController
@RequestMapping("/api/jira/oauth")
@RequiredArgsConstructor
public class JiraOAuthController {

    private final JiraOAuthService oauthService;
    private final JiraWebhookRegistry webhookRegistry;
    private final JiraProperties properties;
    private final CurrentUserResolver currentUserResolver;

    @Operation(summary = "Jira 연동 시작", description = "state를 발급하고 Atlassian 동의 화면 URL을 반환한다.")
    @GetMapping("/authorize")
    public ApiResponse<JiraOAuthAuthorizeResponse> authorize() {
        String authorizeUrl = oauthService.buildAuthorizeUrl(currentUserResolver.currentUserId());
        return ApiResponse.success(new JiraOAuthAuthorizeResponse(authorizeUrl));
    }

    /**
     * 콜백은 브라우저 이동이므로 실패해도 JSON 오류가 아니라 프론트 실패 URL로 돌려보낸다.
     * 사용자가 동의 화면에서 "거부"를 누르면 {@code error} 파라미터가 온다.
     */
    @Operation(summary = "Jira 연동 콜백", description = "토큰을 교환·암호화 저장한 뒤 프론트로 리다이렉트한다.")
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error
    ) {
        if (error != null || code == null) {
            log.warn("Jira 연동 콜백 실패: error={}", error);
            return redirect(properties.failureRedirectUri());
        }

        Long userId;
        try {
            userId = oauthService.handleCallback(code, state);
        } catch (RuntimeException e) {
            log.error("Jira 연동 콜백 처리 실패", e);
            return redirect(properties.failureRedirectUri());
        }

        // 웹훅 등록은 연동 저장이 끝난 뒤 별도로 시도한다. 실패해도 연동은 성공이며
        // 폴백 폴링으로 대시보드가 동작한다.
        try {
            webhookRegistry.registerFor(userId);
        } catch (RuntimeException e) {
            log.warn("Jira 웹훅 등록에 실패했습니다. 폴링으로 계속 동작합니다. userId={}", userId, e);
        }

        return redirect(properties.successRedirectUri());
    }

    private ResponseEntity<Void> redirect(String uri) {
        return ResponseEntity.status(302).location(URI.create(uri)).build();
    }
}
