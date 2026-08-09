package com.sixmen.backend.user.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.user.dto.CurrentUserResponse;
import com.sixmen.backend.user.dto.MattermostLinkCodeResponse;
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
            summary = "Mattermost 페어링 코드 발급",
            description = "이슈 알림 설정 화면의 발급 버튼용. 호출할 때마다 새 코드를 발급하고 이전 코드는 즉시 무효화된다 — 평문은 이 응답에만 담기고 서버에는 해시만 남으므로 다시 조회할 수 없다. 잃어버렸으면 이 API를 다시 호출해 재발급한다. Mattermost 채널에서 \"/on <linkCode>\"를 1회 입력하면 계정이 연결되고 코드는 즉시 무효화된다."
    )
    ApiResponse<MattermostLinkCodeResponse> issueMattermostLinkCode(@AuthenticationPrincipal Long userId);

    @Operation(
            summary = "회원 탈퇴",
            description = "사용자에 연결된 멤버십·참여 후보·도구 계정·OAuth 토큰과 Refresh Token을 모두 삭제합니다. "
                    + "OWNER인 워크스페이스가 있으면 해당 워크스페이스(연동 외부 자원 포함)까지 함께 삭제합니다."
    )
    ApiResponse<Void> withdraw(@AuthenticationPrincipal Long userId);
}
