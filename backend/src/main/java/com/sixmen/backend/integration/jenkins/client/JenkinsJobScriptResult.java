package com.sixmen.backend.integration.jenkins.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * {@code jenkins-job-notification.groovy}의 실행 결과.
 *
 * <p>{@code jobs}는 주입 대상이 될 수 있는 아이템({@code Job})이고, {@code containers}는
 * {@code Job}이 아니어서 주입할 수 없는 아이템(Folder / Multibranch / Organization Folder)이다.
 * 컨테이너를 숨기지 않고 따로 돌려주는 이유는 ADR-0011 결정 6 참조.
 * Multibranch 자체는 {@code containers}에, 그 하위 브랜치 job은 {@code jobs}에
 * {@code recomputed=true}로 들어온다.
 *
 * @param action           실행한 action (LIST / SYNC / ADD / REMOVE)
 * @param credentialAction Credential 동기화 결과 (created / updated / skipped). 주입에서만 동기화한다
 * @param jobs             job별 상태
 * @param containers       주입 대상이 아닌 컨테이너 아이템
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JenkinsJobScriptResult(
        String action,
        String credentialAction,
        List<JobState> jobs,
        List<ContainerItem> containers
) {

    /** Why: 스크립트가 빈 목록을 생략하고 보내도 호출부가 null 검사를 하지 않게 한다. */
    public JenkinsJobScriptResult {
        jobs = jobs == null ? List.of() : List.copyOf(jobs);
        containers = containers == null ? List.of() : List.copyOf(containers);
    }

    /**
     * @param name       job fullName (폴더 안이면 {@code folder/job} 형태)
     * @param itemType   FREESTYLE / PIPELINE / MATRIX / MAVEN / OTHER
     * @param recomputed Multibranch가 인덱싱으로 재계산하는 브랜치 job인지
     * @param injected   실행 후 우리 엔드포인트가 실제로 붙어 있는지
     * @param outcome    listed / injected / removed / unchanged / skipped / failed
     * @param error      {@code outcome=failed}일 때의 사유. 그 외에는 null
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JobState(
            String name,
            String itemType,
            boolean recomputed,
            boolean injected,
            String outcome,
            String error
    ) {
        public boolean failed() {
            return "failed".equals(outcome);
        }
    }

    /**
     * @param name     아이템 fullName
     * @param itemType FOLDER / MULTIBRANCH / ORGANIZATION_FOLDER / OTHER
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ContainerItem(String name, String itemType) {}
}
