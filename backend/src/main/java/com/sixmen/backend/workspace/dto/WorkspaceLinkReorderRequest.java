package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 링크 표시 순서 재정렬 요청.
 *
 * @param orderedIds 원하는 순서대로 나열한 링크 ID. 목록에 없는 링크는 뒤로 밀린다.
 */
public record WorkspaceLinkReorderRequest(
        @Schema(description = "원하는 순서대로 나열한 링크 ID", example = "[3, 1, 2]")
        @NotEmpty(message = "정렬할 링크 ID 목록은 비어 있을 수 없습니다.")
        List<Long> orderedIds
) {}
