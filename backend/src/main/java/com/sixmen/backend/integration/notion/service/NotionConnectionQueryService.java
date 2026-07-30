package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotionConnectionQueryService {

    private final NotionConnectionRepository repository;

    @Transactional(readOnly = true)
    public NotionConnectionInfo getConnection(Long serviceWorkspaceId) {
        if (serviceWorkspaceId == null || serviceWorkspaceId <= 0) {
            throw new IllegalArgumentException("serviceWorkspaceId must be positive");
        }
        return repository.findByServiceWorkspaceId(serviceWorkspaceId)
                .map(NotionConnectionInfo::connected)
                .orElseGet(NotionConnectionInfo::notConnected);
    }
}
