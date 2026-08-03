package com.sixmen.backend.integration.notion.database.service;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemStatus;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Workspace 멤버에게 provider 호출 없이 저장된 Database 매핑 상태를 반환한다. */
@Service
public class NotionDatabaseQueryService {

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionDatabaseMappingRepository mappingRepository;

    public NotionDatabaseQueryService(
            WorkspaceAuthorizationService authorizationService,
            NotionDatabaseMappingRepository mappingRepository
    ) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService는 필수입니다.");
        this.mappingRepository = Objects.requireNonNull(mappingRepository, "mappingRepository는 필수입니다.");
    }

    /** MEMBER 권한을 확인한 뒤 현재 저장된 매핑을 API 응답 형태로 변환한다. */
    @Transactional(readOnly = true)
    public List<NotionDatabaseItemResponse> list(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return mappingRepository.findAllByWorkspaceIdOrderByPurpose(workspaceId).stream()
                .map(NotionDatabaseQueryService::toResponse)
                .toList();
    }

    private static NotionDatabaseItemResponse toResponse(NotionDatabaseMapping mapping) {
        return new NotionDatabaseItemResponse(
                mapping.getPurpose(),
                mapping.getId(),
                mapping.getTitle(),
                mapping.getDatabaseId(),
                mapping.getDataSourceId(),
                mapping.getUrl(),
                mapping.getStatus() == NotionDatabaseMappingStatus.ACTIVE
                        ? NotionDatabaseItemStatus.EXISTING
                        : NotionDatabaseItemStatus.FAILED,
                mapping.getFailureCode());
    }
}
