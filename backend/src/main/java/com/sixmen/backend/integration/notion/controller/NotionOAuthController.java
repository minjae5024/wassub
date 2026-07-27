package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartResult;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartService;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackResult;
import com.sixmen.backend.integration.notion.service.NotionOAuthCallbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 인증된 서비스 사용자의 Notion OAuth 시작 요청을 HTTP 경계에서 처리한다. */
@RestController
@RequestMapping("/api/v1/notion/oauth")
@RequiredArgsConstructor
public class NotionOAuthController {

    private final NotionOAuthStartService notionOAuthStartService;
    private final NotionOAuthCallbackService notionOAuthCallbackService;

    /**
     * 검증된 JWT Principal과 요청의 복귀 경로로 Notion 승인 절차를 시작한다.
     * 사용자 ID를 요청 본문이나 임의 헤더에서 받지 않아 다른 사용자의 연결 시도를 만들 수 없게 한다.
     */
    @PostMapping("/authorize")
    public ApiResponse<NotionOAuthAuthorizeResponse> authorize(
            @AuthenticationPrincipal Long userId,
            @Valid @RequestBody NotionOAuthAuthorizeRequest request,
            HttpServletResponse response
    ) {
        NotionOAuthStartResult result = notionOAuthStartService.start(
                userId,
                request.returnPath(),
                response
        );
        return ApiResponse.success(NotionOAuthAuthorizeResponse.from(result));
    }

    /** Notion redirect 요청을 일회성 쿠키와 state로 검증하고 안전한 프런트 경로로 이동시킨다. */
    @GetMapping("/callback")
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
