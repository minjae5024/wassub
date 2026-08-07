package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.OAuthAuthorizationResponse;
import com.sixmen.backend.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "GitLab Login", description = "GitLab OAuth 로그인 API")
public interface GitLabLoginApi {
    @Operation(summary = "GitLab 로그인 시작", description = "세션에 로그인 목적(LOGIN)과 시작 시각을 저장한 뒤 GitLab OAuth 인가 엔드포인트(/oauth2/authorization/gitlab)로 302 리다이렉트한다. "
            + "인증이 필요 없는 공개 엔드포인트다. 콜백 완료 후 프론트엔드는 발급된 일회용 code를 /api/auth/oauth/exchange로 교환해 SSAFY AT/RT를 받는다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "302", description = "GitLab OAuth 인가 페이지로 리다이렉트")})
    @SecurityRequirements({})
    void login(HttpSession session, HttpServletResponse response) throws IOException;

    @Operation(summary = "워크스페이스 추가용 GitLab 인증 시작",
            description = "이미 로그인한 사용자가 워크스페이스를 추가로 만들 때 사용한다. 세션에 목적(WORKSPACE_SETUP)과 요청자 ID를 저장하고, "
                    + "브라우저가 이어서 이동할 GitLab 인가 주소를 반환한다. 링크 이동으로는 Authorization 헤더를 보낼 수 없어 "
                    + "리다이렉트 대신 주소를 응답한다. 로그인 code는 발급하지 않고 setupTicket만 재발급하며, "
                    + "콜백 완료 후 `{FRONTEND_BASE_URL}/workspaces/new?setupTicket=...`로 되돌린다. "
                    + "GitLab 인증 주체가 요청자와 다르면 실패로 처리한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "이동할 인가 주소 반환", content = @Content(mediaType = "application/json", schema = @Schema(implementation = OAuthAuthorizationResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청")})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<OAuthAuthorizationResponse> workspaceSetup(@AuthenticationPrincipal Long userId, HttpSession session);
}
