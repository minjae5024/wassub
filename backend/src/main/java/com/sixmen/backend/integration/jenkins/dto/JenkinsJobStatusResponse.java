package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import com.sixmen.backend.integration.jenkins.domain.JenkinsJobInjection;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 주입된 job과 각 job의 최근 빌드 결과. 헤더 드롭다운 1단이 쓴다.
 *
 * <p>Jenkins를 호출하지 않고 우리 DB만 읽는다 — 드롭다운은 페이지마다 열리므로
 * {@code GET /jenkins/jobs}처럼 Script Console을 태우면 무겁고, Jenkins가 죽으면 열리지도 않는다.
 *
 * @param jobs 주입 기록이 있는 job. 주입한 순서와 무관하게 job fullName 순이다
 */
public record JenkinsJobStatusResponse(List<Job> jobs) {

    /**
     * @param injections 이 워크스페이스의 주입 기록. 목록의 기준이다
     * @param statuses   job별 최근 빌드 결과. 한 번도 빌드하지 않은 job은 여기에 없다
     */
    public static JenkinsJobStatusResponse from(
            List<JenkinsJobInjection> injections, List<JenkinsBuildStatus> statuses) {
        Map<String, JenkinsBuildStatus> byJob = statuses.stream()
                .collect(Collectors.toMap(JenkinsBuildStatus::getJobFullName, Function.identity(),
                        (first, second) -> first));
        List<Job> jobs = injections.stream()
                .map(JenkinsJobInjection::getJobFullName)
                .sorted()
                .map(name -> {
                    JenkinsBuildStatus status = byJob.get(name);
                    return new Job(name, BuildBadge.from(status == null ? null : status.getBuildStatus()));
                })
                .toList();
        return new JenkinsJobStatusResponse(jobs);
    }

    /** @param name job fullName. 이력 조회에 이 값을 그대로 넘긴다 */
    public record Job(String name, BuildBadge status) {}

    /**
     * 드롭다운이 칠할 색.
     *
     * <p>저장값은 Jenkins 문자열 그대로 다섯 종류다(ADR-0014 결정 5). 그대로 내보내면 프론트가
     * 다섯 갈래로 분기해야 하는데, 드롭다운이 답해야 하는 질문은 "이 job이 정상인가" 하나다.
     * {@code ParameterType}과 같은 방식으로 좁혀서 준다(ADR-0016 결정 6).
     */
    @Schema(description = "job의 최근 빌드 결과를 세 가지로 좁힌 값")
    public enum BuildBadge {

        SUCCESS,
        /** {@code FAILURE} · {@code UNSTABLE} · {@code ABORTED}. "정상이 아니다"로 묶는다. */
        FAILURE,
        /**
         * 성공·실패로 판정할 수 없다. 주입만 하고 한 번도 빌드하지 않은 job({@code null}),
         * {@code NOT_BUILT}, 그리고 우리가 모르는 값이 여기로 온다.
         */
        NONE;

        /** @param jenkinsResult 저장된 Jenkins 결과 문자열. 빌드 이력이 없으면 {@code null} */
        static BuildBadge from(String jenkinsResult) {
            if (jenkinsResult == null) {
                return NONE;
            }
            return switch (jenkinsResult) {
                case "SUCCESS" -> SUCCESS;
                case "FAILURE", "UNSTABLE", "ABORTED" -> FAILURE;
                // Why: NOT_BUILT과 모르는 값을 FAILURE에 넣지 않는다. 플러그인이 새 값을 보내면
                // 실패한 적 없는 job이 🔴가 되는데, 그것은 우리가 확인한 사실이 아니다.
                default -> NONE;
            };
        }
    }
}
