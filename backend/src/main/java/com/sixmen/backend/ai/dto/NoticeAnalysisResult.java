package com.sixmen.backend.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.List;

/**
 * GMS 응답 JSON 파싱 전용 DTO.
 *
 * <p>프로젝트에 전역 Jackson naming-strategy 설정이 없어 필드별로 {@code @JsonProperty}를 명시한다
 * (`ai/docs/IMPLEMENTATION_PLAN.md` §3). {@code deadline}은 ISO-8601로 통일해 {@code LocalDateTime}과
 * 직접 매핑한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NoticeAnalysisResult(
        @JsonProperty("is_important") boolean important,
        @JsonProperty("deadline") LocalDateTime deadline,
        @JsonProperty("summary") String summary,
        @JsonProperty("keywords") List<String> keywords
) {
}
