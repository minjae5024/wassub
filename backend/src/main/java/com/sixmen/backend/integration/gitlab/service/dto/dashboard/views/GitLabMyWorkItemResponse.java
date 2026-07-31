package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

@Schema(description = "내 차례 목록의 항목 하나")
public record GitLabMyWorkItemResponse(

        @Schema(description = "이 MR이 요구하는 것")
        GitLabMyWorkReason reason,

        @Schema(description = "프로젝트 내부 MR 번호(iid). GitLab 전역 id가 아니다", example = "79")
        Long iid,

        @Schema(description = "MR 제목", example = "[S15P11A502-141] Jira 위젯 API 추가기능 구현")
        String title,

        @Schema(description = "GitLab MR 화면 링크. 조립하지 말고 이 값을 그대로 쓴다")
        String webUrl,

        @Schema(description = "source 브랜치", example = "feature/S15P11A502-141-Jira")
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

        @Schema(description = """
                GitLab의 `detailed_merge_status` 원본값. `reason`이 `IN_PROGRESS`일 때
                왜 판정하지 못했는지 보여주는 데 쓴다.
                """, example = "unchecked")
        String detailedMergeStatus,

        @Schema(description = "MR 생성 시각")
        Instant createdAt,

        @Schema(description = "MR 최종 갱신 시각. 같은 reason끼리 정렬하는 기준이다")
        Instant updatedAt
) {
}
