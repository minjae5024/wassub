package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "로그인 사용자의 워크스페이스 접근 상태")
public record WorkspaceAccessResponse(
        @Schema(description = "JOINED | JOIN_AVAILABLE | PROJECT_OWNER_CONNECTION_PENDING | NO_GITLAB_PROJECT") String status,
        @Schema(description = "상태에 해당하는 워크스페이스 목록") List<WorkspaceSummary> workspaces
) {
    @Schema(description = "워크스페이스 요약 정보")
    public record WorkspaceSummary(
            @Schema(description = "워크스페이스 ID") Long workspaceId,
            @Schema(description = "워크스페이스 이름") String name,
            @Schema(description = "실제 참여 중일 때만 채워지는 역할") String role,
            @Schema(description = "종료된 워크스페이스면 true") boolean readonly
    ) {}
}
