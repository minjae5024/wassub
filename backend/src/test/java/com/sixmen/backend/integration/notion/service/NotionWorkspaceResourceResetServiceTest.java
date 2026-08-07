package com.sixmen.backend.integration.notion.service;

import static org.mockito.Mockito.inOrder;

import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionImportantPageRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 외부 resource 의존 순서가 템플릿에서 페이지 방향으로만 해제되는지 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionWorkspaceResourceResetServiceTest {

    @Mock private NotionTemplateSettingRepository templateRepository;
    @Mock private NotionDatabaseMappingRepository databaseRepository;
    @Mock private NotionPageFavoriteRepository favoriteRepository;
    @Mock private NotionImportantPageRepository importantRepository;

    private NotionWorkspaceResourceResetService service;

    @BeforeEach
    void setUp() {
        service = new NotionWorkspaceResourceResetService(
                templateRepository, databaseRepository, favoriteRepository, importantRepository);
    }

    @Test
    void resetsTemplateThenDatabaseThenPageWithWorkspaceBulkDeletes() {
        service.reset(7L);

        var order = inOrder(templateRepository, databaseRepository, favoriteRepository, importantRepository);
        order.verify(templateRepository).deleteAllByWorkspaceIdInBulk(7L);
        order.verify(databaseRepository).deleteAllByWorkspaceIdInBulk(7L);
        order.verify(favoriteRepository).deleteAllByWorkspaceIdInBulk(7L);
        order.verify(importantRepository).deleteAllByWorkspaceIdInBulk(7L);
    }
}
