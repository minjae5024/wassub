package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.RefreshRequest;
import com.sixmen.backend.auth.dto.TokenResponse;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "Auth", description = "인증 관련 API")
public interface AuthApi {
    @Operation(summary = "토큰 재발급", description = "Request Body의 refreshToken을 검증하고 새로운 AT/RT 쌍을 발급한다. 기존 RT는 무효화된다(Rotate). refreshToken은 필수이다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "재발급 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "RT 무효 (서명 무효, 만료, 저장값 불일치 등)", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirements({})
    ApiResponse<TokenResponse> refresh(@RequestBody(description = "검증할 리프레시 토큰", required = true, content = @Content(schema = @Schema(implementation = RefreshRequest.class))) RefreshRequest request);

    @Operation(summary = "로그아웃", description = "Authorization Bearer AT가 필요하다. 인증된 사용자의 Redis 저장 RT를 삭제하여 세션을 종료한다. 로그아웃 후에도 이미 발급된 AT는 만료 시까지 유효하다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그아웃 완료. 응답 body에는 성공 여부, 상태 코드, 메시지, 타임스탬프가 포함되며 data는 null이다.", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<Void> logout(@AuthenticationPrincipal Long userId);
}
