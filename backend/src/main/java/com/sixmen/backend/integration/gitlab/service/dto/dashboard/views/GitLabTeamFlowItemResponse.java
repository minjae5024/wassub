package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "열린 MR 목록의 항목 하나. draft는 담기지 않는다")
public record GitLabTeamFlowItemResponse(

        @Schema(description = "프로젝트 내부 MR 번호(iid). GitLab 전역 id가 아니다", example = "53")
        Long iid,

        @Schema(description = "MR 제목", example = "[S15P11A502-77] Notion 연결 해제")
        String title,

        @Schema(description = "GitLab MR 화면 링크. 조립하지 말고 이 값을 그대로 쓴다")
        String webUrl,

        @Schema(description = "source 브랜치", example = "feature/S15P11A502-77-notion-disconnect")
        String sourceBranch,

        @Schema(description = "target 브랜치", example = "develop")
        String targetBranch,

        @Schema(description = "MR 작성자")
        GitLabUserResponse author,

        @Schema(description = "지정된 리뷰어. 없으면 빈 배열")
        List<GitLabUserResponse> reviewers,

        @Schema(description = """
                사람이 남긴 코멘트 수. GitLab의 `user_notes_count`이며 시스템 노트
                (`assigned to @x`, `added 3 commits` 등)는 제외된 값이다.
                """, example = "1")
        int userNotesCount,

        @Schema(description = "GitLab의 `detailed_merge_status` 원본값", example = "mergeable")
        String detailedMergeStatus,

        @Schema(description = """
                MR 최신 커밋 SHA. `views/merge-requests/{iid}`를 호출할 때 `sha` 파라미터로
                그대로 넘긴다.
                """, example = "8271b6322db4bda9c7268a779ca7a1451d7274bf")
        String sha,

        @Schema(description = "MR 생성 시각. 이 값의 오름차순으로 정렬되어 있다")
        Instant createdAt,

        @Schema(description = "MR 최종 갱신 시각. 시스템 이벤트(라벨 변경·리베이스)로도 갱신된다")
        Instant updatedAt
) {
}
