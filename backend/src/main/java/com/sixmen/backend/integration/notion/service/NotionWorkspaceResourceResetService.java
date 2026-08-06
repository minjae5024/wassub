package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionImportantPageRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** provider Workspace에 종속된 로컬 상태를 의존 순서대로 한 트랜잭션에서 제거한다. */
@Service
public class NotionWorkspaceResourceResetService {

    private final NotionTemplateSettingRepository templateRepository;
    private final NotionDatabaseMappingRepository databaseRepository;
    private final NotionPageFavoriteRepository favoriteRepository;
    private final NotionImportantPageRepository importantRepository;

    public NotionWorkspaceResourceResetService(
            NotionTemplateSettingRepository templateRepository,
            NotionDatabaseMappingRepository databaseRepository,
            NotionPageFavoriteRepository favoriteRepository,
            NotionImportantPageRepository importantRepository
    ) {
        this.templateRepository = Objects.requireNonNull(templateRepository, "templateRepository는 필수입니다.");
        this.databaseRepository = Objects.requireNonNull(databaseRepository, "databaseRepository는 필수입니다.");
        this.favoriteRepository = Objects.requireNonNull(favoriteRepository, "favoriteRepository는 필수입니다.");
        this.importantRepository = Objects.requireNonNull(importantRepository, "importantRepository는 필수입니다.");
    }

    /** 템플릿 → Database 매핑 → 개인 즐겨찾기 → 공용 중요문서 순서로 원자적으로 제거한다. */
    @Transactional
    public void reset(Long workspaceId) {
        requirePositive(workspaceId);
        templateRepository.deleteAllByWorkspaceIdInBulk(workspaceId);
        databaseRepository.deleteAllByWorkspaceIdInBulk(workspaceId);
        favoriteRepository.deleteAllByWorkspaceIdInBulk(workspaceId);
        importantRepository.deleteAllByWorkspaceIdInBulk(workspaceId);
    }

    private static void requirePositive(Long workspaceId) {
        if (workspaceId == null || workspaceId <= 0) {
            throw new IllegalArgumentException("workspaceId는 양수여야 합니다.");
        }
    }
}
