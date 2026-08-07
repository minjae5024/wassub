package com.sixmen.backend.integration.jira.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 칸반 카드 드래그로 옮길 목표 열.
 *
 * <p>칸반은 카테고리 3열로만 나누므로 목표는 카테고리 하나로 충분하다. 특정 상태를 지정하지는
 * 않는다.
 *
 * @param targetStatusCategory {@code new} | {@code indeterminate} | {@code done}
 */
public record TransitionRequest(
        @NotBlank(message = "이동할 상태 카테고리가 필요합니다.")
        @Pattern(regexp = "new|indeterminate|done", message = "상태 카테고리는 new, indeterminate, done 중 하나여야 합니다.")
        String targetStatusCategory
) {
}
