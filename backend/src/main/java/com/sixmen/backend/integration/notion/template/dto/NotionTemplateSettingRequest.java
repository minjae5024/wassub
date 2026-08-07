package com.sixmen.backend.integration.notion.template.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record NotionTemplateSettingRequest(
        @NotNull NotionDatabasePurpose purpose,
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 100000) String markdown
) {
}
