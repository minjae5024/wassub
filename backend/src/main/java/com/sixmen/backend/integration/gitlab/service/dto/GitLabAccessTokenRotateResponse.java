package com.sixmen.backend.integration.gitlab.service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "GitLab PAT rotate 결과")
public record GitLabAccessTokenRotateResponse(
        @Schema(description = "신규 PAT ID") Long accessTokenId,
        @Schema(description = "신규 만료 일시") Instant expiresAt,
        @Schema(description = "rotate 성공 여부") boolean rotated
) {}
