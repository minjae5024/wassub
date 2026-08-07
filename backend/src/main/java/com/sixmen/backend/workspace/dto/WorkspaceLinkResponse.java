package com.sixmen.backend.workspace.dto;

import com.sixmen.backend.workspace.domain.WorkspaceLink;
import io.swagger.v3.oas.annotations.media.Schema;

/** 워크스페이스 외부 링크 응답. */
public record WorkspaceLinkResponse(
        @Schema(description = "링크 ID", example = "1") Long id,
        @Schema(description = "표시 이름", example = "회의록") String label,
        @Schema(description = "외부 URL", example = "https://example.com/notes") String url,
        @Schema(description = "표시 순서(오름차순)", example = "0") int sortOrder
) {
    public static WorkspaceLinkResponse from(WorkspaceLink link) {
        return new WorkspaceLinkResponse(link.getId(), link.getLabel(), link.getUrl(), link.getSortOrder());
    }
}
