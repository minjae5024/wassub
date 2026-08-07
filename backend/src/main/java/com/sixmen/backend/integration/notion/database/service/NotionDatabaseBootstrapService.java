package com.sixmen.backend.integration.notion.database.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionDatabaseResource;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseBootstrapResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseOverallStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseParentPageResponse;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * OWNER의 기존 페이지 아래에 네 기본 Database를 순차적으로 준비한다.
 *
 * <p>이 orchestration 자체는 트랜잭션을 열지 않는다. 상태 서비스의 짧은 독립 트랜잭션 사이에서
 * 외부 Notion 호출을 수행해 DB 잠금과 네트워크 대기를 겹치지 않는다.
 */
@Slf4j
@Service
public class NotionDatabaseBootstrapService {

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionApiService notionApiService;
    private final NotionDatabaseMappingStateService stateService;

    /** 권한, provider 호출, 상태 전이를 서로 분리된 협력자로 주입받는다. */
    public NotionDatabaseBootstrapService(
            WorkspaceAuthorizationService authorizationService,
            NotionApiService notionApiService,
            NotionDatabaseMappingStateService stateService
    ) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService는 필수입니다.");
        this.notionApiService = Objects.requireNonNull(notionApiService, "notionApiService는 필수입니다.");
        this.stateService = Objects.requireNonNull(stateService, "stateService는 필수입니다.");
    }

    /** OWNER와 canonical 부모를 확인한 뒤 목적별 결과를 실패 격리하여 반환한다. */
    public NotionDatabaseBootstrapResponse bootstrap(Long userId, Long workspaceId, String parentPageId) {
        authorizationService.requireOwner(userId, workspaceId);
        NotionPageSummary parent = notionApiService.retrievePage(workspaceId, parentPageId);
        List<NotionDatabaseWorkItem> workItems = stateService.prepare(workspaceId, parent.id());

        List<NotionDatabaseItemResponse> items = new ArrayList<>(workItems.size());
        // ponytail: prepare가 반환한 enum 순서를 그대로 순회해야 provider 생성 순서와 응답 순서가 항상 일치한다.
        for (NotionDatabaseWorkItem workItem : workItems) {
            items.add(process(workspaceId, parent.id(), workItem));
        }
        return aggregate(parent, items);
    }

    private NotionDatabaseItemResponse process(
            Long workspaceId,
            String parentPageId,
            NotionDatabaseWorkItem workItem
    ) {
        if (workItem.status() == NotionDatabaseMappingStatus.ACTIVE) {
            return item(workItem, workItem.databaseId(), workItem.dataSourceId(), workItem.url(),
                    NotionDatabaseItemStatus.EXISTING, null);
        }
        if (workItem.status() == NotionDatabaseMappingStatus.RECONCILIATION_REQUIRED) {
            return item(workItem, workItem.databaseId(), workItem.dataSourceId(), workItem.url(),
                    NotionDatabaseItemStatus.FAILED, NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
        }

        NotionDatabaseWorkItem claimed;
        try {
            claimed = stateService.claim(workItem.mappingId());
        } catch (IllegalStateException exception) {
            // ponytail: prepare 이후 다른 요청이 먼저 선점한 stale work item은 내부 상태 오류가 아니라 동시 실행 충돌이다.
            throw new BusinessException(HttpStatus.CONFLICT, "이미 생성 중인 Database 매핑이 있습니다.");
        }
        boolean createdThisRequest = claimed.databaseId() == null;
        String databaseId = claimed.databaseId();

        if (databaseId == null) {
            NotionDatabaseResource created;
            try {
                created = notionApiService.createDatabase(workspaceId, parentPageId, claimed.purpose());
            } catch (NotionConnectionUnavailableException exception) {
                return fail(claimed, null, NotionDatabaseFailureCode.CONNECTION_UNAVAILABLE);
            } catch (NotionApiException exception) {
                if (isCreateOutcomeUnknown(exception.failure())) {
                    return requireReconciliation(claimed);
                }
                return fail(claimed, null, failureCode(exception.failure()));
            }
            databaseId = created.id();
            recordCreatedDatabaseId(workspaceId, claimed, databaseId);
        }

        try {
            NotionDatabaseResource retrieved = notionApiService.retrieveDatabase(workspaceId, databaseId);
            if (retrieved.dataSourceIds() == null || retrieved.dataSourceIds().isEmpty()
                    || retrieved.dataSourceIds().getFirst() == null
                    || retrieved.dataSourceIds().getFirst().isBlank()) {
                return fail(claimed, databaseId, NotionDatabaseFailureCode.INVALID_RESPONSE);
            }
            String dataSourceId = retrieved.dataSourceIds().getFirst();
            stateService.activate(claimed.mappingId(), dataSourceId, retrieved.url());
            return item(claimed, databaseId, dataSourceId, retrieved.url(),
                    createdThisRequest ? NotionDatabaseItemStatus.CREATED : NotionDatabaseItemStatus.EXISTING,
                    null);
        } catch (NotionConnectionUnavailableException exception) {
            return fail(claimed, databaseId, NotionDatabaseFailureCode.CONNECTION_UNAVAILABLE);
        } catch (NotionApiException exception) {
            // ponytail: databaseId 저장 뒤에는 POST 결과가 확정됐으므로 조회 실패 분류와 무관하게 FAILED에서 재개한다.
            return fail(claimed, databaseId, failureCode(exception.failure()));
        }
    }

    private NotionDatabaseItemResponse requireReconciliation(NotionDatabaseWorkItem workItem) {
        stateService.requireReconciliation(workItem.mappingId());
        return item(workItem, workItem.databaseId(), workItem.dataSourceId(), workItem.url(),
                NotionDatabaseItemStatus.FAILED, NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
    }

    private void recordCreatedDatabaseId(
            Long workspaceId,
            NotionDatabaseWorkItem workItem,
            String databaseId
    ) {
        try {
            stateService.recordDatabaseId(workItem.mappingId(), databaseId);
        } catch (RuntimeException exception) {
            // ponytail: provider 생성은 되돌릴 수 없으므로 운영 복구에 필요한 비민감 식별자만 남긴다.
            log.error("Notion Database ID 저장 실패: workspaceId={}, purpose={}, databaseId={}",
                    workspaceId, workItem.purpose(), databaseId);
            throw exception;
        }
    }

    private NotionDatabaseItemResponse fail(
            NotionDatabaseWorkItem workItem,
            String databaseId,
            NotionDatabaseFailureCode failureCode
    ) {
        stateService.fail(workItem.mappingId(), failureCode);
        return item(workItem, databaseId, null, null, NotionDatabaseItemStatus.FAILED, failureCode);
    }

    private static NotionDatabaseFailureCode failureCode(NotionApiFailure failure) {
        return switch (failure) {
            case BAD_REQUEST -> NotionDatabaseFailureCode.BAD_REQUEST;
            case UNAUTHORIZED -> NotionDatabaseFailureCode.CONNECTION_UNAVAILABLE;
            case FORBIDDEN -> NotionDatabaseFailureCode.FORBIDDEN;
            case NOT_FOUND -> NotionDatabaseFailureCode.NOT_FOUND;
            case CONFLICT -> NotionDatabaseFailureCode.CONFLICT;
            case RATE_LIMITED -> NotionDatabaseFailureCode.RATE_LIMITED;
            case PROVIDER_UNAVAILABLE -> NotionDatabaseFailureCode.PROVIDER_UNAVAILABLE;
            case NETWORK_ERROR -> NotionDatabaseFailureCode.NETWORK_ERROR;
            case INVALID_RESPONSE -> NotionDatabaseFailureCode.INVALID_RESPONSE;
            case UNKNOWN_PROVIDER_ERROR -> NotionDatabaseFailureCode.UNKNOWN_PROVIDER_ERROR;
        };
    }

    private static boolean isCreateOutcomeUnknown(NotionApiFailure failure) {
        return switch (failure) {
            case NETWORK_ERROR, PROVIDER_UNAVAILABLE, INVALID_RESPONSE, UNKNOWN_PROVIDER_ERROR -> true;
            default -> false;
        };
    }

    private static NotionDatabaseItemResponse item(
            NotionDatabaseWorkItem workItem,
            String databaseId,
            String dataSourceId,
            String url,
            NotionDatabaseItemStatus status,
            NotionDatabaseFailureCode failureCode
    ) {
        return new NotionDatabaseItemResponse(
                workItem.purpose(), workItem.mappingId(), workItem.purpose().databaseTitle(),
                databaseId, dataSourceId, url, status, failureCode);
    }

    private static NotionDatabaseBootstrapResponse aggregate(
            NotionPageSummary parent,
            List<NotionDatabaseItemResponse> items
    ) {
        int createdCount = count(items, NotionDatabaseItemStatus.CREATED);
        int existingCount = count(items, NotionDatabaseItemStatus.EXISTING);
        int failedCount = count(items, NotionDatabaseItemStatus.FAILED);
        NotionDatabaseOverallStatus overallStatus = failedCount == 0
                ? NotionDatabaseOverallStatus.COMPLETED
                : NotionDatabaseOverallStatus.PARTIAL;
        return new NotionDatabaseBootstrapResponse(
                overallStatus,
                new NotionDatabaseParentPageResponse(parent.id(), parent.title(), parent.url()),
                items,
                createdCount,
                existingCount,
                failedCount);
    }

    private static int count(List<NotionDatabaseItemResponse> items, NotionDatabaseItemStatus status) {
        return Math.toIntExact(items.stream().filter(item -> item.status() == status).count());
    }
}
