package com.sixmen.backend.integration.jenkins.dto;

import com.sixmen.backend.integration.jenkins.client.JenkinsJobScriptResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Set;

/**
 * Jenkins job 목록과 주입 현황.
 *
 * @param jobs       주입 대상이 될 수 있는 job
 * @param containers 주입 대상이 아닌 컨테이너 아이템 (Folder / Multibranch / Organization Folder)
 */
public record JenkinsJobListResponse(
        List<Job> jobs,
        List<Container> containers
) {

    /**
     * Groovy 스크립트 결과와 DB 주입 기록을 합쳐 응답을 만든다.
     *
     * @param script       {@code LIST} 실행 결과 — Jenkins의 실제 상태
     * @param recordedJobs 우리 DB에 주입 기록이 있는 job fullName
     */
    public static JenkinsJobListResponse from(
            JenkinsJobScriptResult script, Set<String> recordedJobs) {
        List<Job> jobs = script.jobs().stream()
                .map(state -> new Job(
                        state.name(),
                        state.itemType(),
                        state.injected(),
                        recordedJobs.contains(state.name()),
                        state.recomputed()))
                .toList();
        List<Container> containers = script.containers().stream()
                .map(container -> new Container(container.name(), container.itemType()))
                .toList();
        return new JenkinsJobListResponse(jobs, containers);
    }

    /**
     * @param name       job fullName
     * @param itemType   FREESTYLE / PIPELINE / MATRIX / MAVEN / OTHER
     * @param injected   Jenkins의 job 설정에 우리 엔드포인트가 실제로 있는지 (진실)
     * @param recorded   우리 DB에 주입 기록이 있는지 (의도)
     * @param recomputed Multibranch가 인덱싱으로 재계산하는 브랜치 job인지
     */
    public record Job(
            String name,
            String itemType,
            @Schema(description = "Jenkins 실제 설정에 우리 엔드포인트가 있는지") boolean injected,
            @Schema(description = "우리 DB에 주입 기록이 있는지") boolean recorded,
            @Schema(description = "재인덱싱 시 주입이 사라질 수 있는 브랜치 job인지") boolean recomputed
    ) {}

    /**
     * @param name     아이템 fullName
     * @param itemType FOLDER / MULTIBRANCH / ORGANIZATION_FOLDER / OTHER
     */
    @Schema(description = "JobProperty를 붙일 수 없어 주입 대상이 아닌 아이템. "
            + "Multibranch의 경우 하위 브랜치 job이 jobs에 들어온다.")
    public record Container(String name, String itemType) {}
}
