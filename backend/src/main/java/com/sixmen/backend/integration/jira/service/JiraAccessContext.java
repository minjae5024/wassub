package com.sixmen.backend.integration.jira.service;

/**
 * Jira 호출 1회에 필요한 접근 정보.
 *
 * @param accessToken 복호화된 access token. <b>로그·응답에 남기지 않는다.</b>
 * @param cloudId     API base {@code https://api.atlassian.com/ex/jira/{cloudId}} 조립용
 * @param siteUrl     {@code https://xxx.atlassian.net}
 */
public record JiraAccessContext(String accessToken, String cloudId, String siteUrl) {
}
