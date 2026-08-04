package com.sixmen.backend.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.URL;

/**
 * 워크스페이스 외부 링크 생성/수정 요청.
 *
 * @param label 대시보드에 표시할 이름
 * @param url   이동할 외부 URL. http/https만 허용한다(scheme 검증은 서비스에서 한다).
 */
public record WorkspaceLinkRequest(
        @Schema(description = "표시 이름", example = "회의록")
        @NotBlank(message = "링크 이름은 필수입니다.")
        @Size(max = 100, message = "링크 이름은 100자 이하여야 합니다.")
        String label,

        @Schema(description = "외부 URL (http/https)", example = "https://example.com/notes")
        @NotBlank(message = "URL은 필수입니다.")
        @Size(max = 2048, message = "URL은 2048자 이하여야 합니다.")
        @URL(message = "올바른 URL 형식이 아닙니다.")
        String url
) {}
