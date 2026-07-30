package com.sixmen.backend.integration.jira.dto;

import java.time.Instant;

/**
 * {@code GET /api/jira/connection} 응답. (프론트엔드-API-명세서 §3.1)
 *
 * <p>프론트는 대시보드 진입 전에 이 값으로 연동 버튼 노출 여부를 판단한다. 연동은 팀(workspace)
 * 단위이며 {@code JiraConnectionService}가 workspace 연결에서 값을 채운다.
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
}
