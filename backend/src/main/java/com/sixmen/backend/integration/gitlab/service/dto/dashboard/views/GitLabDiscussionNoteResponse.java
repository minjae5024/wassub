package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "사람이 남긴 리뷰 코멘트 하나. 시스템 노트는 담기지 않는다")
public record GitLabDiscussionNoteResponse(

        @Schema(description = "GitLab note ID", example = "2686001")
        Long noteId,

        @Schema(description = "코멘트 작성자")
        GitLabUserResponse author,

        @Schema(description = """
                코멘트 본문 **원문**. GitLab 마크다운이 그대로 들어 있다 — 렌더링은 프론트가 한다.
                """)
        String body,

        @Schema(description = "코멘트 작성 시각. 이 값의 오름차순으로 정렬되어 있다")
        Instant createdAt,

        @Schema(description = "코멘트 수정 시각. createdAt과 다르면 수정된 코멘트다")
        Instant updatedAt
) {
}
