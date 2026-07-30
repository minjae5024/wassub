package com.sixmen.backend.integration.gitlab.service.dto.dashboard.mergerequest;

import com.sixmen.backend.integration.gitlab.service.dto.dashboard.common.GitLabUserResponse;
import java.time.Instant;
import java.util.List;

// Why: GitLab의 MR 목록은 상세와 같은 객체 모양을 반환한다. 목록에서 이 필드들을 함께 내려주면
// 충돌 판별·리뷰 지정·병목 계산에 MR별 상세 조회를 추가로 부르지 않아도 된다.
public record GitLabMergeRequestResponse(
        Long mergeRequestId,
        Long iid,
        String title,
        String state,
        GitLabUserResponse author,
        String webUrl,
        String mergeStatus,
        String sourceBranch,
        String targetBranch,
        List<GitLabUserResponse> assignees,
        List<GitLabUserResponse> reviewers,
        boolean draft,
        int userNotesCount,
        Instant createdAt,
        Instant updatedAt,
        String detailedMergeStatus,
        boolean hasConflicts,
        boolean blockingDiscussionsResolved
) {
}
