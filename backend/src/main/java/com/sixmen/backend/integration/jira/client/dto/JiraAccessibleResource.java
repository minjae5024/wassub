package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code GET https://api.atlassian.com/oauth/token/accessible-resources} 응답 항목.
 *
 * @param id     cloudId. API base {@code /ex/jira/{cloudId}}에 쓴다
 * @param url    사이트 주소 {@code https://xxx.atlassian.net}. 프론트 딥링크 조립용으로 저장한다
 * @param name   사이트 이름
 * @param scopes 실제로 부여된 스코프. 요청한 것과 다를 수 있어 연동 시 로그로 확인한다
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraAccessibleResource(
        String id,
        String url,
        String name,
        List<String> scopes
) {
}
