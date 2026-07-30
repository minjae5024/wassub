package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@code GET /rest/api/3/user/search} 결과 1건.
 *
 * <p>email로 검색하면 매칭된 사용자의 {@code accountId}를 얻는다. GDPR로 {@code emailAddress}는
 * 응답에서 가려질 수 있으나(null), 검색 자체는 서버가 email로 매칭하므로 accountId는 돌아온다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraUserSearchResult(String accountId, String emailAddress, String displayName) {
}
