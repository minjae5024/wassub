package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * MR 카드를 펼쳤을 때 필요한 리뷰 코멘트와 CI 상태. 서로 독립인 GitLab 호출 2회를 동시에 던져 조립한다.
 *
 * <p>MR 메타데이터(제목·브랜치·작성자)는 담지 않는다 — 호출자가 {@code views/merge-requests}에서 이미
 * 받았다. 중복해서 내리면 두 응답이 어긋날 수 있다.
 */
@Schema(description = "MR 리뷰 상세 — 리뷰 코멘트와 Jenkins CI 상태")
public record GitLabMergeRequestReviewResponse(

        @Schema(description = "요청한 MR iid를 그대로 되돌려준다. 응답을 카드에 매칭할 때 쓴다", example = "53")
        Long iid,

        @Schema(description = "요청한 SHA를 그대로 되돌려준다",
                example = "8271b6322db4bda9c7268a779ca7a1451d7274bf")
        String sha,

        @Schema(description = """
                사람이 남긴 리뷰 코멘트. **GitLab의 discussions/notes 2단 구조를 평탄화한 배열**이다 —
                이 프로젝트는 인라인 diff 코멘트를 쓰지 않아 묶을 스레드가 없다. `createdAt` 오름차순으로
                정렬 완료이며, 없으면 빈 배열이다.

                시스템 노트(`assigned to @x`, `added 3 commits`, `approved this merge request`)는
                제외했다 — 실측(2026-07-31) MR 53의 discussion 9건 중 8건이 시스템 노트였다.
                따라서 이 배열의 길이는 `items[].userNotesCount`와 일치한다.
                """)
        List<GitLabDiscussionNoteResponse> discussions,

        @Schema(description = """
                코멘트가 100건을 넘겨 잘렸으면 true. 조용히 자르지 않는다.
                """, example = "false")
        boolean discussionsTruncated,

        @Schema(description = """
                CI 상태. 같은 `name`이 여러 번 실행됐으면 최신 1건만 담는다.

                **빈 배열은 실패가 아니다** — 빌드 대기 중이거나 Jenkins가 아직 상태를 올리지 않은
                상태다. 실측(2026-07-31) Jenkins는 빌드 완료 시점에만 상태를 올린다.
                """)
        List<GitLabCiStatusResponse> ciStatuses
) {
}
