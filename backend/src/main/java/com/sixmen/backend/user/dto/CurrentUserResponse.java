package com.sixmen.backend.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 로그인한 사용자의 신원. GitLab 대시보드에서 "내 것"을 가려내는 데 쓴다.
 */
@Schema(description = "로그인한 사용자 정보")
public record CurrentUserResponse(
        @Schema(description = "서비스 사용자 ID", example = "20")
        Long userId,

        @Schema(description = "서비스에 등록된 이름", example = "김기호")
        String name,

        @Schema(description = "서비스에 등록된 이메일", example = "11kkh19@naver.com")
        String email,

        @Schema(description = "GitLab 사용자 숫자 ID. GitLab 계정이 없으면 null", example = "30128")
        Long gitlabUserId,

        @Schema(description = "GitLab username", example = "11kkh19")
        String gitlabUsername,

        @Schema(description = "GitLab 표시 이름", example = "김기호")
        String gitlabName,

        @Schema(description = "GitLab 아바타 URL")
        String gitlabAvatarUrl,

        @Schema(description = "GitLab 인스턴스 호스트", example = "lab.ssafy.com")
        String gitlabInstanceId
) {
}
