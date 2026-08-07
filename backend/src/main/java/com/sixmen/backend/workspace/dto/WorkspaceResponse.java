package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "워크스페이스 생성 결과")
public record WorkspaceResponse(
        @Schema(description = "워크스페이스 ID") Long workspaceId,
        @Schema(description = "워크스페이스 이름") String name,
        @Schema(description = "워크스페이스 상태") String status,
        @Schema(description = "요청자의 워크스페이스 역할") String role
) {}
