package com.sixmen.backend.auth.controller;

import com.sixmen.backend.auth.dto.LoginRequest;
import com.sixmen.backend.auth.dto.RefreshRequest;
import com.sixmen.backend.auth.dto.SignupRequest;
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
    @Operation(summary = "로그인", description = "이메일/비밀번호로 AT/RT를 발급한다. 이메일은 올바른 이메일 형식이어야 하며, 비밀번호는 필수이다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그인 성공, 토큰 발급", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "입력값 검증 실패", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "이메일 또는 비밀번호 불일치", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirements({})
    ApiResponse<TokenResponse> login(@RequestBody(description = "이메일과 비밀번호", required = true, content = @Content(schema = @Schema(implementation = LoginRequest.class))) LoginRequest request);

    @Operation(summary = "회원가입", description = "새 사용자를 등록하고 즉시 AT/RT를 발급한다. 이름은 필수이며 최대 50자, 이메일은 올바른 형식이면서 최대 255자이다. 비밀번호는 대소문자와 숫자를 각각 포함한 8자 이상이어야 하고 passwordConfirm과 일치해야 한다. terms는 true여야 한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "회원가입 성공, 토큰 발급", content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "입력값 검증 실패 (이름/이메일/비밀번호/비밀번호 확인 누락, 비밀번호 정책 위반, 약관 미동의, 비밀번호 불일치 등)", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "이미 가입된 이메일", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirements({})
    ApiResponse<TokenResponse> signup(@RequestBody(description = "회원가입 정보", required = true, content = @Content(schema = @Schema(implementation = SignupRequest.class))) SignupRequest request);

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
