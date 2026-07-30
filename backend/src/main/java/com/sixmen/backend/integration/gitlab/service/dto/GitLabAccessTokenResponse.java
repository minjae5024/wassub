package com.sixmen.backend.integration.gitlab.service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "GitLab PAT 상태 정보")
public record GitLabAccessTokenResponse(
        @Schema(description = "PAT ID") Long accessTokenId,
        @Schema(description = "만료 일시") Instant expiresAt,
        @Schema(description = "활성 상태 여부") boolean active
) {}
