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
    public NotionConnectionInfo getConnection(Long serviceUserId) {
        if (serviceUserId == null || serviceUserId <= 0) {
            throw new IllegalArgumentException("serviceUserId must be positive");
        }
        return repository.findByServiceUserId(serviceUserId)
                .map(NotionConnectionInfo::connected)
                .orElseGet(NotionConnectionInfo::notConnected);
    }
}
