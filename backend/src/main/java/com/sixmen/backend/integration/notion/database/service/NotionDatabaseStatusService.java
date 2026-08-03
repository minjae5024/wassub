package com.sixmen.backend.integration.notion.database.service;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseConfigurationStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseOverallStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseStatusItemResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseStatusResponse;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Workspace 멤버에게 네 고정 Database의 로컬 저장 상태만 제공한다. */
@Service
@Transactional(readOnly = true)
public class NotionDatabaseStatusService {

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionDatabaseMappingRepository mappingRepository;

    public NotionDatabaseStatusService(
            WorkspaceAuthorizationService authorizationService,
            NotionDatabaseMappingRepository mappingRepository
    ) {
        this.authorizationService = Objects.requireNonNull(
                authorizationService, "authorizationService는 필수입니다.");
        this.mappingRepository = Objects.requireNonNull(mappingRepository, "mappingRepository는 필수입니다.");
    }

    /** OWNER와 MEMBER 모두 provider 상태와 무관하게 저장된 네 목적의 준비 상태를 조회한다. */
    public NotionDatabaseStatusResponse getStatus(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        Map<NotionDatabasePurpose, NotionDatabaseMapping> byPurpose = new EnumMap<>(NotionDatabasePurpose.class);
        mappingRepository.findAllByWorkspaceIdOrderByPurpose(workspaceId)
                .forEach(mapping -> byPurpose.put(mapping.getPurpose(), mapping));

        var items = Arrays.stream(NotionDatabasePurpose.values())
                .map(purpose -> toItem(purpose, byPurpose.get(purpose)))
                .toList();
        boolean completed = items.stream()
                .allMatch(item -> item.status() == NotionDatabaseConfigurationStatus.ACTIVE);
        return new NotionDatabaseStatusResponse(
                completed ? NotionDatabaseOverallStatus.COMPLETED : NotionDatabaseOverallStatus.PARTIAL,
                items);
    }

    private static NotionDatabaseStatusItemResponse toItem(
            NotionDatabasePurpose purpose,
            NotionDatabaseMapping mapping
    ) {
        if (mapping == null) {
            return new NotionDatabaseStatusItemResponse(
                    purpose, null, purpose.databaseTitle(), null, null, null, null,
                    NotionDatabaseConfigurationStatus.NOT_CONFIGURED, null);
        }
        return new NotionDatabaseStatusItemResponse(
                purpose,
                mapping.getId(),
                mapping.getTitle(),
                mapping.getParentPageId(),
                mapping.getDatabaseId(),
                mapping.getDataSourceId(),
                mapping.getUrl(),
                responseStatus(mapping.getStatus()),
                mapping.getFailureCode());
    }

    private static NotionDatabaseConfigurationStatus responseStatus(NotionDatabaseMappingStatus status) {
        return switch (status) {
            case PENDING -> NotionDatabaseConfigurationStatus.PENDING;
            case CREATING -> NotionDatabaseConfigurationStatus.CREATING;
            case ACTIVE -> NotionDatabaseConfigurationStatus.ACTIVE;
            case FAILED -> NotionDatabaseConfigurationStatus.FAILED;
            case RECONCILIATION_REQUIRED -> NotionDatabaseConfigurationStatus.RECONCILIATION_REQUIRED;
        };
    }
}
