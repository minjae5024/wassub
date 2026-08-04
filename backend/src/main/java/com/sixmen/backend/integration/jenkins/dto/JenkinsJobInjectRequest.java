package com.sixmen.backend.integration.jenkins.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import java.util.List;

/**
 * 웹훅 주입/제거 대상 지정.
 *
 * <p>전건({@code all=true})과 단건({@code jobNames})은 함께 쓸 수 없다(ADR-0011 결정 4).
 * 둘 다 주면 어느 쪽이 우선인지 호출자가 알 수 없고, 둘 다 비우면 아무 일도 하지 않는 요청이
 * 200으로 성공한다.
 *
 * @param all      true면 Jenkins의 주입 가능한 job 전체를 대상으로 한다
 * @param jobNames 대상 job fullName 목록. 폴더 안이면 {@code folder/job} 형태
 */
public record JenkinsJobInjectRequest(
        @Schema(description = "주입 가능한 job 전체를 대상으로 할지", example = "false")
        boolean all,

        @Schema(description = "대상 job fullName 목록", example = "[\"be-ci\", \"team/fe-cd\"]")
        List<String> jobNames
) {

    @JsonIgnore
    @AssertTrue(message = "all=true 또는 jobNames 중 정확히 하나를 지정해야 합니다.")
    public boolean isExactlyOneTargetSpecified() {
        boolean hasNames = jobNames != null && !jobNames.isEmpty();
        return all != hasNames;
    }

    /** {@code all=false}일 때의 대상 목록. 중복은 제거한다. */
    @JsonIgnore
    public List<String> distinctJobNames() {
        return jobNames == null ? List.of() : jobNames.stream().distinct().toList();
    }
}
