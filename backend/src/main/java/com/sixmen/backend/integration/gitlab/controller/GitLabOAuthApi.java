package com.sixmen.backend.integration.gitlab.controller;

import com.sixmen.backend.global.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "GitLab Integration", description = "GitLab 도구 연동 OAuth API")
public interface GitLabOAuthApi {
    @Operation(summary = "GitLab 연동 시작", description = "로그인된 사용자의 식별자를 세션에 저장한 뒤 GitLab OAuth 인가 엔드포인트(/oauth2/authorization/gitlab)로 302 리다이렉트한다. "
            + "세션에 저장된 사용자 식별자와 시작 시각은 OAuth 콜백(GitLabOAuthSuccessHandler)에서 검증에 사용되며, 5분 이내에 콜백이 완료되지 않으면 연동이 만료 처리된다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "302", description = "GitLab OAuth 인가 페이지로 리다이렉트"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    void connect(@AuthenticationPrincipal Long userId, HttpSession session, HttpServletResponse response) throws IOException;
}
