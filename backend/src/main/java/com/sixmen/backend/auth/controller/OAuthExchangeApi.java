package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.OAuthCodeExchangeRequest;
import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Auth", description = "인증 관련 API")
public interface OAuthExchangeApi {
    @Operation(summary = "OAuth 로그인 코드 교환", description = "GitLab 로그인 콜백에서 발급된 60초 일회용 code를 원자적으로 소비하고 SSAFY AT/RT를 발급한다. "
            + "code는 한 번만 소비할 수 있으며, 이미 소비했거나 만료된 code는 401을 반환한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "교환 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "code 누락", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "code가 무효하거나 이미 소비됨", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirements({})
    ApiResponse<TokenResponse> exchange(@RequestBody(description = "일회용 code", required = true, content = @Content(schema = @Schema(implementation = OAuthCodeExchangeRequest.class))) OAuthCodeExchangeRequest request);
}
