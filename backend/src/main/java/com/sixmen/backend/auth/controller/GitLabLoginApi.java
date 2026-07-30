package com.sixmen.backend.auth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

@Tag(name = "GitLab Login", description = "GitLab OAuth 로그인 API")
public interface GitLabLoginApi {
    @Operation(summary = "GitLab 로그인 시작", description = "세션에 로그인 목적(LOGIN)과 시작 시각을 저장한 뒤 GitLab OAuth 인가 엔드포인트(/oauth2/authorization/gitlab)로 302 리다이렉트한다. "
            + "인증이 필요 없는 공개 엔드포인트다. 콜백 완료 후 프론트엔드는 발급된 일회용 code를 /api/auth/oauth/exchange로 교환해 SSAFY AT/RT를 받는다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "302", description = "GitLab OAuth 인가 페이지로 리다이렉트")})
    @SecurityRequirements({})
    void login(HttpSession session, HttpServletResponse response) throws IOException;
}
