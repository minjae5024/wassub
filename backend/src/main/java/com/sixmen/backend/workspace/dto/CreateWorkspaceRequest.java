package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(description = "GitLab 프로젝트 기반 워크스페이스 생성 요청")
public record CreateWorkspaceRequest(
        @Schema(description = "GitLab 프로젝트 ID") @NotNull Long projectId,
        @Schema(description = "GitLab 프로젝트 발견 콜백에서 발급된 setup ticket") @NotBlank String setupTicket
) {}
