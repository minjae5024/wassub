package com.sixmen.backend.integration.jira.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Jira 동적 웹훅이 보내는 페이로드.
 *
 * <p><b>실제 전달 검증 전이다</b>(공인 HTTPS 주소가 없어 Jira → 우리 서버 호출을 확인하지 못했다).
 * 따라서 모든 필드를 선택적으로 다루고, 모르는 필드는 무시한다. 형태가 조금 달라도 수신 자체는
 * 실패하지 않아야 한다 — 웹훅 응답이 실패하면 Jira가 재전송·비활성 처리를 한다.
 *
 * @param webhookEvent {@code jira:issue_updated}, {@code comment_created} 등
 * @param timestamp    이벤트 발생 시각 (epoch millis)
 * @param user         이슈 계열 이벤트의 변경자
 * @param changelog    변경 내역. 코멘트 계열에는 없다
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JiraWebhookPayload(
        String webhookEvent,
        Long timestamp,
        Issue issue,
        User user,
        Changelog changelog,
        Comment comment
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Issue(String key, Fields fields) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fields(String summary, Project project) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Project(String key) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(String accountId, String displayName) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Changelog(List<Item> items) {

        public List<Item> itemsOrEmpty() {
            return items == null ? List.of() : items;
        }
    }

    /**
     * @param field 바뀐 필드 이름 ({@code status}, {@code assignee}…)
     * @param from  변경 전 표시값 (Jira 필드명은 {@code fromString})
     * @param to    변경 후 표시값 (Jira 필드명은 {@code toString})
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(
            String field,
            @JsonProperty("fromString") String from,
            // toString은 record 컴포넌트 이름으로 쓸 수 없다(Object.toString과 충돌).
            @JsonProperty("toString") String to
    ) {
    }

    /** 코멘트 계열 이벤트에는 changelog 대신 이게 온다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Comment(User author) {
    }

    public String projectKey() {
        if (issue == null || issue.fields() == null || issue.fields().project() == null) {
            return null;
        }
        return issue.fields().project().key();
    }

    public String issueKey() {
        return issue == null ? null : issue.key();
    }

    public String summary() {
        return issue == null || issue.fields() == null ? null : issue.fields().summary();
    }

    /** 이슈 이벤트는 최상위 {@code user}, 코멘트 이벤트는 {@code comment.author}가 변경자다. */
    public String actorName() {
        if (user != null && user.displayName() != null) {
            return user.displayName();
        }
        if (comment != null && comment.author() != null) {
            return comment.author().displayName();
        }
        return null;
    }
}
