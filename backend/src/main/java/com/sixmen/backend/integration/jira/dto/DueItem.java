package com.sixmen.backend.integration.jira.dto;

/**
 * 기한 임박 이슈 1건 — 위젯 W5. (프론트엔드-API-명세서 §3.5)
 *
 * @param dueDate 마감일 {@code yyyy-MM-dd} (시각 없음)
 * @param dDay    마감까지 남은 일수. 음수는 기한 초과
 */
public record DueItem(
        String key,
        String summary,
        String statusName,
        String statusCategory,
        String dueDate,
        int dDay
) {
}
