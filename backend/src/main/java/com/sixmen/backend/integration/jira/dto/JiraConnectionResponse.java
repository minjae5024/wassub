package com.sixmen.backend.integration.jira.dto;

import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import java.time.Instant;

/**
 * {@code GET /api/jira/connection} 응답. (프론트엔드-API-명세서 §3.1)
 *
 * <p>프론트는 대시보드 진입 전에 이 값으로 연동 버튼 노출 여부를 판단한다.
 *
 * @param connected   연동 여부. false면 위젯 API가 모두 404
 * @param connectedAt 연동 시각. 미연동이면 null
 * @param siteUrl     {@code https://xxx.atlassian.net}. 이슈 딥링크 {@code {siteUrl}/browse/{key}}
 *                    조립에 쓴다. 미연동이면 null
 */
public record JiraConnectionResponse(
        boolean connected,
        Instant connectedAt,
        String siteUrl
) {

    public static JiraConnectionResponse disconnected() {
        return new JiraConnectionResponse(false, null, null);
    }

    /**
     * 연동 시각은 공통 연동에, siteUrl은 Jira 전용 상세에 있다. 상세가 없으면 siteUrl만 null.
     */
    public static JiraConnectionResponse from(ExternalOAuthToken connection, JiraConnectionDetail detail) {
        return new JiraConnectionResponse(
                true,
                connection.getCreatedAt(),
                detail == null ? null : detail.getSiteUrl());
    }
}
