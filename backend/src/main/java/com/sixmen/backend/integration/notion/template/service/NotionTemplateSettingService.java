package com.sixmen.backend.integration.notion.template.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingRequest;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingResponse;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class NotionTemplateSettingService {

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionTemplateSettingRepository settingRepository;
    private final NotionDatabaseMappingRepository mappingRepository;

    public NotionTemplateSettingService(
            WorkspaceAuthorizationService authorizationService,
            NotionTemplateSettingRepository settingRepository,
            NotionDatabaseMappingRepository mappingRepository
    ) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService is required");
        this.settingRepository = Objects.requireNonNull(settingRepository, "settingRepository is required");
        this.mappingRepository = Objects.requireNonNull(mappingRepository, "mappingRepository is required");
    }

    public List<NotionTemplateSettingResponse> list(Long userId, Long workspaceId) {
        authorizationService.requireMember(userId, workspaceId);
        return settingRepository.findAllByWorkspaceId(workspaceId).stream()
                .map(NotionTemplateSettingResponse::from)
                .toList();
    }

    @Transactional
    public NotionTemplateSettingResponse update(
            Long userId,
            Long workspaceId,
            NotionTemplateSettingRequest request
    ) {
        authorizationService.requireMember(userId, workspaceId);
        Objects.requireNonNull(request, "request is required");
        NotionDatabaseMapping mapping = mappingRepository
                .findByWorkspaceIdAndPurposeForUpdate(workspaceId, request.purpose())
                .filter(candidate -> candidate.getStatus() == NotionDatabaseMappingStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.CONFLICT,
                        "활성화된 Notion Database 매핑이 없습니다."
                ));
        NotionTemplateSetting setting = settingRepository
                .findByWorkspaceIdAndPurpose(workspaceId, request.purpose())
                .map(existing -> {
                    existing.update(mapping.getId(), request.title(), request.markdown());
                    return existing;
                })
                .orElseGet(() -> NotionTemplateSetting.create(
                        workspaceId,
                        request.purpose(),
                        mapping.getId(),
                        request.title(),
                        request.markdown()
                ));
        return NotionTemplateSettingResponse.from(settingRepository.save(setting));
    }
}
