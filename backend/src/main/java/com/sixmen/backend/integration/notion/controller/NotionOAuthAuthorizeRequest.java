package com.sixmen.backend.integration.notion.controller;

import jakarta.validation.constraints.NotBlank;

/** Notion OAuth 승인 시작 요청에서 브라우저가 돌아갈 내부 경로만 전달받는다. */
public record NotionOAuthAuthorizeRequest(
        @NotBlank(message = "returnPath는 비어 있을 수 없습니다.")
        String returnPath
) {
}
