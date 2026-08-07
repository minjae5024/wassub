package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "워크스페이스 참여 결과")
public record JoinWorkspaceResponse(
        @Schema(description = "워크스페이스 ID") Long workspaceId,
        @Schema(description = "참여자의 워크스페이스 역할") String role,
        @Schema(description = "참여 시각") Instant joinedAt
) {}
