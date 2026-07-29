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
}
