package com.sixmen.backend.integration.notion.template.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import org.junit.jupiter.api.Test;

class NotionTemplateSettingTest {

    @Test
    void markdown의_앞뒤_공백과_줄바꿈을_그대로_보존한다() {
        String markdown = "\n# 회의록\n\n- 안건 1  \n";

        NotionTemplateSetting setting = NotionTemplateSetting.create(
                10L, NotionDatabasePurpose.MEETING, 20L, " 회의 템플릿 ", markdown);

        assertThat(setting.getWorkspaceId()).isEqualTo(10L);
        assertThat(setting.getDatabaseMappingId()).isEqualTo(20L);
        assertThat(setting.getTitle()).isEqualTo("회의 템플릿");
        assertThat(setting.getMarkdown()).isEqualTo(markdown);
    }

    @Test
    void 빈_Markdown과_10만자를_초과한_Markdown은_거절한다() {
        assertThatThrownBy(() -> NotionTemplateSetting.create(
                10L, NotionDatabasePurpose.MEETING, 20L, "회의 템플릿", " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NotionTemplateSetting.create(
                10L, NotionDatabasePurpose.MEETING, 20L, "회의 템플릿", "a".repeat(100_001)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 수정하면_현재_데이터베이스_매핑과_템플릿_원문을_교체한다() {
        NotionTemplateSetting setting = NotionTemplateSetting.create(
                10L, NotionDatabasePurpose.MEETING, 20L, "회의 템플릿", "# 기존");
        String markdown = "\n# 변경\n";

        setting.update(30L, " 새 회의 템플릿 ", markdown);

        assertThat(setting.getDatabaseMappingId()).isEqualTo(30L);
        assertThat(setting.getTitle()).isEqualTo("새 회의 템플릿");
        assertThat(setting.getMarkdown()).isEqualTo(markdown);
    }
}
