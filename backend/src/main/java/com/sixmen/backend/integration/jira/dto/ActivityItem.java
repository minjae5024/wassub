package com.sixmen.backend.integration.jira.dto;

import com.sixmen.backend.integration.jira.entity.JiraIssueEvent;

/**
 * 최근 활동 1건 — 위젯 W4. (프론트엔드-API-명세서 §3.4)
 *
 * <p>두 가지 출처에서 만들어진다.
 * <ul>
 *   <li><b>REST</b>(웹훅 이전): 언제 바뀌었는지만 안다. {@code actor} 이하가 전부 null</li>
 *   <li><b>이벤트 로그</b>(웹훅 이후): 누가 무엇을 어떻게 바꿨는지까지 안다</li>
 * </ul>
 *
 * <p>기존 필드는 어느 출처에서도 항상 채워진다. 프론트는 {@code actor}가 null인지로 표현을
 * 나누면 된다.
 *
 * @param statusName     상태 원문("진행 중" 등). Jira 설정마다 달라지므로 값 비교에 쓰지 말 것
 * @param statusCategory 상태 분류. 구분이 필요하면 이 값을 쓴다
 * @param updated        마지막 수정 시각 (ISO 8601)
 * @param actor          변경자 이름. REST 출처면 null
 * @param changeField    바뀐 필드({@code status}, {@code assignee}…). 코멘트 등은 null
 * @param from           변경 전 값. null 가능
 * @param to             변경 후 값. null 가능
 */
public record ActivityItem(
        String key,
        String summary,
        String statusName,
        String statusCategory,
        String updated,
        String actor,
        String changeField,
        String from,
        String to
) {

    /** REST 출처 — 변경 상세는 알 수 없다. */
    public static ActivityItem fromRest(String key, String summary, String statusName,
                                        String statusCategory, String updated) {
        return new ActivityItem(key, summary, statusName, statusCategory, updated,
                null, null, null, null);
    }

    /**
     * 이벤트 로그 출처.
     *
     * <p>이벤트는 "그 시점의 변경"이라 현재 상태를 담고 있지 않다. 상태 배지를 계속 보여주기 위해,
     * status 변경 이벤트면 변경 후 값을 {@code statusName}으로 쓴다.
     */
    public static ActivityItem fromEvent(JiraIssueEvent event) {
        boolean statusChange = "status".equals(event.getChangeField());
        return new ActivityItem(
                event.getIssueKey(),
                event.getIssueSummary(),
                statusChange ? event.getToValue() : null,
                null,
                event.getOccurredAt().toString(),
                event.getActorName(),
                event.getChangeField(),
                event.getFromValue(),
                event.getToValue());
    }
}
