package com.sixmen.backend.integration.jira.dto;

/**
 * 칸반 카드 — 이슈 1건. (프론트엔드-API-명세서 §2 공통 타입)
 *
 * @param key            이슈 키. 딥링크는 {@code {siteUrl}/browse/{key}}
 * @param statusCategory {@code new} / {@code indeterminate} / {@code done}
 * @param assigneeName   미할당이면 null
 * @param assigneeAvatar 24x24 프로필 URL. 미할당이면 null
 * @param priority       미설정이면 null
 */
public record IssueCard(
        String key,
        String summary,
        String statusCategory,
        String assigneeName,
        String assigneeAvatar,
        String issueType,
        String priority
) {
}
