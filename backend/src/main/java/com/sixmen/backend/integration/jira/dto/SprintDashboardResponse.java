package com.sixmen.backend.integration.jira.dto;

import java.util.List;

/**
 * 스프린트 대시보드 — 위젯 W1·W2·W3. (프론트엔드-API-명세서 §3.3)
 *
 * <p>Jira 이슈를 1회만 조회해 세 위젯의 데이터를 함께 조립한다.
 *
 * @param hasActiveSprint 진행 중인 스프린트 유무. false는 <b>오류가 아니다</b>
 * @param summary         활성 스프린트가 없으면 null
 * @param workload        총합(done+doing+todo) 내림차순 정렬
 */
public record SprintDashboardResponse(
        boolean hasActiveSprint,
        SprintSummary summary,
        Kanban kanban,
        List<MemberWorkload> workload
) {

    /** 활성 스프린트가 없을 때의 정상 응답. */
    public static SprintDashboardResponse empty() {
        return new SprintDashboardResponse(false, null, Kanban.empty(), List.of());
    }

    /**
     * W1 — 스프린트 요약.
     *
     * @param goal        미설정이면 빈 문자열 (null 아님)
     * @param startDate   Jira 원본 ISO 8601 문자열
     * @param endDate     Jira 원본 ISO 8601 문자열
     * @param dDay        종료까지 남은 일수. 음수는 경과, 종료일 미설정이면 null
     * @param progressPct 0~100. 서버에서 반올림 완료
     */
    public record SprintSummary(
            String name,
            String goal,
            String startDate,
            String endDate,
            Integer dDay,
            int totalIssues,
            int doneIssues,
            int progressPct
    ) {
    }

    /** W2 — 칸반 보드. 서버가 statusCategory로 3분류해서 보낸다. */
    public record Kanban(List<IssueCard> todo, List<IssueCard> inProgress, List<IssueCard> done) {

        public static Kanban empty() {
            return new Kanban(List.of(), List.of(), List.of());
        }
    }

    /**
     * W3 — 팀원 1명의 작업량.
     *
     * @param name   담당자 이름. 담당자 없는 이슈는 "미할당"으로 묶인다
     * @param avatar "미할당" 항목은 null
     */
    public record MemberWorkload(String name, String avatar, int done, int doing, int todo) {

        public int total() {
            return done + doing + todo;
        }
    }
}
