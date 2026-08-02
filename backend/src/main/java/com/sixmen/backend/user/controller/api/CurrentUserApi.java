package com.sixmen.backend.user.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.user.dto.CurrentUserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@Tag(name = "Current User", description = "로그인한 사용자 조회 API")
@SecurityRequirement(name = "bearerAuth")
public interface CurrentUserApi {

    @Operation(
            summary = "로그인한 사용자 조회",
            description = "Access Token 주체의 정보와 로그인 시 저장된 GitLab 신원을 반환합니다. GitLab 호출은 없습니다."
    )
    ApiResponse<CurrentUserResponse> getCurrentUser(@AuthenticationPrincipal Long userId);

    @Operation(
            summary = "회원 탈퇴",
            description = "사용자에 연결된 멤버십·참여 후보·도구 계정·OAuth 토큰과 Refresh Token을 모두 삭제합니다. "
                    + "OWNER인 워크스페이스가 남아 있으면 409를 반환하므로, 워크스페이스를 먼저 삭제해야 합니다."
    )
    ApiResponse<Void> withdraw(@AuthenticationPrincipal Long userId);
}
