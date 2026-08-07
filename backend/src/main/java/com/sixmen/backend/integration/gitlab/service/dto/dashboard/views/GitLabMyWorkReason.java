package com.sixmen.backend.integration.gitlab.service.dto.dashboard.views;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 열린 Merge Request 하나가 호출자에게 요구하는 것. 한 MR은 하나만 갖는다 —
 * 사용자가 지금 할 행동은 하나이기 때문이다.
 *
 * <p>선언 순서가 곧 정렬 우선순위다. 막혀 있는 것이 앞이고 {@code IN_PROGRESS}가 마지막이다.
 */
@Schema(description = """
        MR이 호출자에게 요구하는 것. 한국어 라벨은 클라이언트가 매핑한다.

        | 값 | 판정 근거 |
        |---|---|
        | `CONFLICT` | `detailed_merge_status = "conflict"` |
        | `REPLY_NEEDED` | `user_notes_count > 0` (사람이 남긴 리뷰 코멘트가 있음) |
        | `REVIEW_REQUESTED` | 호출자가 남의 MR의 `reviewers` 또는 `assignees`에 포함 |
        | `READY_TO_MERGE` | `detailed_merge_status = "mergeable"` |
        | `IN_PROGRESS` | 위 어디에도 걸리지 않음 (`unchecked`·`checking`·`preparing` 등) |
        """)
public enum GitLabMyWorkReason {

    CONFLICT,
    REPLY_NEEDED,
    REVIEW_REQUESTED,
    READY_TO_MERGE,

    /**
     * 판정하지 못한 상태. 행동이 아니므로 {@code actionableCount}에 넣지 않지만 목록에는 남긴다.
     * 버리면 화면에서 MR이 조용히 사라진다.
     */
    IN_PROGRESS
}
