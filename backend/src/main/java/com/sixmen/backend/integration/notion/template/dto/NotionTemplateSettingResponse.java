package com.sixmen.backend.integration.notion.template.dto;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;

public record NotionTemplateSettingResponse(
        NotionDatabasePurpose purpose,
        String title,
        String markdown
) {

    public static NotionTemplateSettingResponse from(NotionTemplateSetting setting) {
        return new NotionTemplateSettingResponse(
                setting.getPurpose(),
                setting.getTitle(),
                setting.getMarkdown()
        );
    }
}
