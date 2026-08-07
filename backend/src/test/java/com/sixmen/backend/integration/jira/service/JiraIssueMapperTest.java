package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.jira.client.dto.JiraIssuesResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 선행 관계 해석.
 *
 * <p>여기가 틀리면 <b>막힌 작업이 "시작 가능"으로 보인다.</b> 특히 방향 판별은 링크 타입 이름만
 * 보면 뒤집히므로(내가 막는 것 vs 내가 막히는 것) 양방향을 모두 고정한다.
 */
class JiraIssueMapperTest {

    private static JiraIssuesResponse.Issue issue(String key, String categoryKey, List<JiraIssuesResponse.IssueLink> links) {
        return new JiraIssuesResponse.Issue(key, new JiraIssuesResponse.Fields(
                key + " 요약",
                new JiraIssuesResponse.Status("상태", new JiraIssuesResponse.StatusCategory(categoryKey, "표시명")),
                null, null, null, null, null, links));
    }

    /** 상대가 inwardIssue인 링크 — 상대가 나에게 무언가를 하는 관계다. */
    private static JiraIssuesResponse.IssueLink inwardLink(String id, String inwardLabel, JiraIssuesResponse.Issue counterpart) {
        return new JiraIssuesResponse.IssueLink(
                id, new JiraIssuesResponse.LinkType("Blocks", inwardLabel, "blocks"), counterpart, null);
    }

    /** 상대가 outwardIssue인 링크 — 내가 상대에게 무언가를 하는 관계다. */
    private static JiraIssuesResponse.IssueLink outwardLink(String id, String outwardLabel, JiraIssuesResponse.Issue counterpart) {
        return new JiraIssuesResponse.IssueLink(
                id, new JiraIssuesResponse.LinkType("Blocks", "is blocked by", outwardLabel), null, counterpart);
    }

    @Nested
    @DisplayName("관계 유형")
    class RelationType {

        @Test
        @DisplayName("상대가 나를 막으면 blocking이다")
        void blockedByIsBlocking() {
            var link = inwardLink("1", "is blocked by", issue("SCRUM-21", "new", null));
            assertThat(JiraIssueMapper.relationTypeOf(link)).isEqualTo("blocking");
        }

        @Test
        @DisplayName("★ 내가 상대를 막는 관계는 blocking이 아니다 (방향이 뒤집히면 안 된다)")
        void blocksIsNotBlocking() {
            var link = outwardLink("2", "blocks", issue("SCRUM-99", "new", null));
            assertThat(JiraIssueMapper.relationTypeOf(link)).isEqualTo("reference");
        }

        @Test
        @DisplayName("상대 완료가 필요하면 required다")
        void requiredByIsRequired() {
            var link = inwardLink("3", "is required by", issue("SCRUM-18", "new", null));
            assertThat(JiraIssueMapper.relationTypeOf(link)).isEqualTo("required");
        }

        @Test
        @DisplayName("참고 관계는 reference다")
        void relatesIsReference() {
            var link = inwardLink("4", "relates to", issue("SCRUM-30", "new", null));
            assertThat(JiraIssueMapper.relationTypeOf(link)).isEqualTo("reference");
        }
    }

    @Nested
    @DisplayName("작업 가능 상태")
    class Availability {

        @Test
        @DisplayName("선행이 없으면 ready다")
        void noLinksIsReady() {
            assertThat(JiraIssueMapper.availabilityOf(issue("SCRUM-24", "new", null))).isEqualTo("ready");
        }

        @Test
        @DisplayName("미완료 blocking이 있으면 blocked다")
        void incompleteBlockingIsBlocked() {
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "is blocked by", issue("SCRUM-21", "indeterminate", null))));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("blocked");
        }

        @Test
        @DisplayName("미완료 required가 있으면 waiting이다")
        void incompleteRequiredIsWaiting() {
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "is required by", issue("SCRUM-18", "new", null))));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("waiting");
        }

        @Test
        @DisplayName("선행이 모두 완료면 ready다")
        void allDoneIsReady() {
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "is blocked by", issue("SCRUM-21", "done", null)),
                    inwardLink("2", "is required by", issue("SCRUM-18", "done", null))));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("ready");
        }

        @Test
        @DisplayName("blocking과 required가 함께 미완료면 blocked가 우선이다")
        void blockedWinsOverWaiting() {
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "is required by", issue("SCRUM-18", "new", null)),
                    inwardLink("2", "is blocked by", issue("SCRUM-21", "new", null))));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("blocked");
        }

        @Test
        @DisplayName("reference는 미완료여도 영향을 주지 않는다")
        void referenceDoesNotAffect() {
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "relates to", issue("SCRUM-30", "new", null))));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("ready");
        }

        @Test
        @DisplayName("★ 선행 이슈의 상태를 모르면 완료로 치지 않는다")
        void unknownStatusIsNotDone() {
            var counterpart = new JiraIssuesResponse.Issue("SCRUM-21", null);
            var target = issue("SCRUM-24", "new", List.of(
                    inwardLink("1", "is blocked by", counterpart)));
            assertThat(JiraIssueMapper.availabilityOf(target)).isEqualTo("blocked");
        }
    }
}
