package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartResult;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartService;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackResult;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** WASSUB Workspace OWNER의 Notion OAuth 시작 요청과 provider callback을 HTTP 경계에서 처리한다. */
@RestController
@RequiredArgsConstructor
public class NotionOAuthController {

    private final NotionOAuthStartService notionOAuthStartService;
    private final NotionOAuthCallbackService notionOAuthCallbackService;
    private final WorkspaceAuthorizationService authorizationService;

    /**
     * 검증된 JWT Principal, OWNER 권한, WASSUB Workspace와 복귀 경로로 Notion 승인 절차를 시작한다.
     * 사용자 ID를 요청 본문이나 임의 헤더에서 받지 않아 다른 사용자의 연결 시도를 만들 수 없게 한다.
     */
    @PostMapping("/api/workspaces/{workspaceId}/integrations/notion/oauth/authorize")
    public ApiResponse<NotionOAuthAuthorizeResponse> authorize(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody NotionOAuthAuthorizeRequest request,
            HttpServletResponse response
    ) {
        authorizationService.requireOwner(userId, workspaceId);
        NotionOAuthStartResult result = notionOAuthStartService.start(
                userId,
                workspaceId,
                request.returnPath(),
                response
        );
        return ApiResponse.success(NotionOAuthAuthorizeResponse.from(result));
    }

    /** Notion redirect 요청을 일회성 쿠키와 state로 검증하고 안전한 프런트 경로로 이동시킨다. */
    @GetMapping("/api/notion/oauth/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false, name = "error") String providerError,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        NotionOAuthCallbackResult result = notionOAuthCallbackService.handle(
                code, state, providerError, request, response);
        return ResponseEntity.status(302).location(result.redirectUri()).build();
    }
}
