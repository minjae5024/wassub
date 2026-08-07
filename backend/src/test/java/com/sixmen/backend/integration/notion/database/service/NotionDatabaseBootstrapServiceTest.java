package com.sixmen.backend.integration.notion.database.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionDatabaseResource;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseBootstrapResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemStatus;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseOverallStatus;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/** 외부 호출과 짧은 상태 트랜잭션 사이의 bootstrap 순서 계약을 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionDatabaseBootstrapServiceTest {

    private static final Long USER_ID = 3L;
    private static final Long WORKSPACE_ID = 7L;
    private static final String PARENT_ID = "parent-page-id";

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionApiService notionApiService;
    @Mock private NotionDatabaseMappingStateService stateService;

    private NotionDatabaseBootstrapService service;

    @BeforeEach
    void setUp() {
        service = new NotionDatabaseBootstrapService(authorizationService, notionApiService, stateService);
        when(notionApiService.retrievePage(WORKSPACE_ID, PARENT_ID))
                .thenReturn(new NotionPageSummary(
                        "canonical-parent", "Project", "https://notion.so/canonical-parent", null, "edited"));
    }

    /** OWNER 또는 canonical parent 확인이 뒤로 밀리면 권한 없는 요청이 상태를 선점할 수 있다. */
    @Test
    void bootstrap_ownerCreatesFourDatabasesAndStoresDataSources() {
        List<NotionDatabaseWorkItem> workItems = Arrays.stream(NotionDatabasePurpose.values())
                .map(purpose -> pending(100L + purpose.ordinal(), purpose, null))
                .toList();
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(workItems);
        for (NotionDatabaseWorkItem workItem : workItems) {
            NotionDatabasePurpose purpose = workItem.purpose();
            when(stateService.claim(workItem.mappingId()))
                    .thenReturn(creating(workItem.mappingId(), purpose, null));
            String databaseId = "database-" + purpose.name();
            when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", purpose))
                    .thenReturn(new NotionDatabaseResource(databaseId, "create-url", List.of()));
            when(notionApiService.retrieveDatabase(WORKSPACE_ID, databaseId))
                    .thenReturn(new NotionDatabaseResource(
                            databaseId, "https://notion.so/" + databaseId,
                            List.of("data-source-" + purpose.name())));
        }

        NotionDatabaseBootstrapResponse response = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        InOrder order = inOrder(authorizationService, notionApiService, stateService);
        order.verify(authorizationService).requireOwner(USER_ID, WORKSPACE_ID);
        order.verify(notionApiService).retrievePage(WORKSPACE_ID, PARENT_ID);
        order.verify(stateService).prepare(WORKSPACE_ID, "canonical-parent");
        for (NotionDatabaseWorkItem item : workItems) {
            String databaseId = "database-" + item.purpose().name();
            String dataSourceId = "data-source-" + item.purpose().name();
            order.verify(stateService).claim(item.mappingId());
            order.verify(notionApiService).createDatabase(WORKSPACE_ID, "canonical-parent", item.purpose());
            order.verify(stateService).recordDatabaseId(item.mappingId(), databaseId);
            order.verify(notionApiService).retrieveDatabase(WORKSPACE_ID, databaseId);
            order.verify(stateService).activate(item.mappingId(), dataSourceId,
                    "https://notion.so/" + databaseId);
        }
        assertThat(response.overallStatus()).isEqualTo(NotionDatabaseOverallStatus.COMPLETED);
        assertThat(response.parentPage().notionPageId()).isEqualTo("canonical-parent");
        assertThat(response.items()).extracting(item -> item.status())
                .containsOnly(NotionDatabaseItemStatus.CREATED);
        assertThat(response.createdCount()).isEqualTo(4);
        assertThat(response.existingCount()).isZero();
        assertThat(response.failedCount()).isZero();
    }

    /** 저장된 databaseId를 새 POST로 덮거나 CREATED로 집계하면 조회 재개의 의미가 깨진다. */
    @Test
    void resumedDatabaseIdIsCountedAsExisting() {
        NotionDatabaseWorkItem active = new NotionDatabaseWorkItem(
                101L, NotionDatabasePurpose.MEETING, NotionDatabaseMappingStatus.ACTIVE,
                "canonical-parent", "database-active", "data-source-active", "https://notion.so/active");
        NotionDatabaseWorkItem resumed = failed(102L, NotionDatabasePurpose.DAILY_SCRUM, "database-resumed");
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(List.of(active, resumed));
        when(stateService.claim(102L))
                .thenReturn(creating(102L, NotionDatabasePurpose.DAILY_SCRUM, "database-resumed"));
        when(notionApiService.retrieveDatabase(WORKSPACE_ID, "database-resumed"))
                .thenReturn(new NotionDatabaseResource(
                        "database-resumed", "https://notion.so/resumed", List.of("data-source-resumed")));

        NotionDatabaseBootstrapResponse response = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(notionApiService, never()).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING);
        verify(notionApiService, never()).retrieveDatabase(WORKSPACE_ID, "database-active");
        verify(notionApiService, never()).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.DAILY_SCRUM);
        verify(stateService).claim(102L);
        verify(notionApiService).retrieveDatabase(WORKSPACE_ID, "database-resumed");
        verify(stateService).activate(102L, "data-source-resumed", "https://notion.so/resumed");
        assertThat(response.items()).extracting(item -> item.status())
                .containsExactly(NotionDatabaseItemStatus.EXISTING, NotionDatabaseItemStatus.EXISTING);
        assertThat(response.createdCount()).isZero();
        assertThat(response.existingCount()).isEqualTo(2);
    }

    /** 확정적인 4xx 생성 실패는 FAILED로 기록되어 다음 요청에서 다시 선점할 수 있어야 한다. */
    @Test
    void deterministicCreateFailureRemainsRetryableFailed() {
        NotionDatabaseWorkItem pending = pending(101L, NotionDatabasePurpose.MEETING, null);
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(List.of(pending));
        when(stateService.claim(101L)).thenReturn(creating(101L, NotionDatabasePurpose.MEETING, null));
        when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING))
                .thenThrow(new NotionApiException(NotionApiFailure.FORBIDDEN));

        NotionDatabaseBootstrapResponse response = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(stateService).fail(101L, NotionDatabaseFailureCode.FORBIDDEN);
        verify(stateService, never()).requireReconciliation(101L);
        assertThat(response.overallStatus()).isEqualTo(NotionDatabaseOverallStatus.PARTIAL);
        assertThat(response.items().get(0).failureCode()).isEqualTo(NotionDatabaseFailureCode.FORBIDDEN);
        assertThat(response.failedCount()).isEqualTo(1);
        assertThat(response.createdCount()).isZero();
    }

    /** Notion HTTP 400은 생성 결과가 확정된 실패이므로 자동 조정 상태가 아니라 재시도 가능한 FAILED여야 한다. */
    @Test
    void badRequestCreateFailureRemainsRetryableFailed() {
        NotionDatabaseWorkItem pending = pending(101L, NotionDatabasePurpose.MEETING, null);
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(List.of(pending));
        when(stateService.claim(101L)).thenReturn(creating(101L, NotionDatabasePurpose.MEETING, null));
        when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING))
                .thenThrow(new NotionApiException(NotionApiFailure.valueOf("BAD_REQUEST")));

        NotionDatabaseBootstrapResponse response = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(stateService).fail(101L, NotionDatabaseFailureCode.BAD_REQUEST);
        verify(stateService, never()).requireReconciliation(101L);
        assertThat(response.items().getFirst().failureCode()).isEqualTo(NotionDatabaseFailureCode.BAD_REQUEST);
    }

    /** prepare 뒤 다른 요청이 먼저 선점한 경쟁을 500으로 노출하면 동시 요청 계약이 깨진다. */
    @Test
    void claimRaceReturnsConflictBeforeProviderCall() {
        NotionDatabaseWorkItem pending = pending(101L, NotionDatabasePurpose.MEETING, null);
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(List.of(pending));
        when(stateService.claim(101L)).thenThrow(new IllegalStateException("이미 선점됨"));

        assertThatThrownBy(() -> service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting("status").isEqualTo(HttpStatus.CONFLICT);

        verify(notionApiService, never()).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING);
    }

    /** 결과 불명 POST를 FAILED로 풀면 다음 요청이 같은 Database를 중복 생성할 수 있다. */
    @ParameterizedTest
    @EnumSource(value = NotionApiFailure.class, names = {
            "NETWORK_ERROR", "PROVIDER_UNAVAILABLE", "INVALID_RESPONSE", "UNKNOWN_PROVIDER_ERROR"
    })
    void uncertainCreateFailureRequiresReconciliationAndDoesNotRetryPost(NotionApiFailure failure) {
        NotionDatabaseWorkItem pending = pending(101L, NotionDatabasePurpose.MEETING, null);
        NotionDatabaseWorkItem reconciliation = reconciliationRequired(
                101L, NotionDatabasePurpose.MEETING);
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent"))
                .thenReturn(List.of(pending), List.of(reconciliation));
        when(stateService.claim(101L)).thenReturn(creating(101L, NotionDatabasePurpose.MEETING, null));
        when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING))
                .thenThrow(new NotionApiException(failure));

        NotionDatabaseBootstrapResponse first = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);
        NotionDatabaseBootstrapResponse second = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(stateService).requireReconciliation(101L);
        verify(stateService, never()).fail(eq(101L), any(NotionDatabaseFailureCode.class));
        verify(notionApiService, times(1)).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING);
        assertThat(first.items().getFirst().failureCode())
                .isEqualTo(NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
        assertThat(second.items().getFirst().failureCode())
                .isEqualTo(NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
    }

    /** databaseId 저장 뒤 조회 실패를 결과 불명으로 처리하면 안전한 조회 재개 대신 수동 조정에 갇힌다. */
    @Test
    void retrieveFailureRemainsFailedAndResumesWithoutSecondPost() {
        NotionDatabaseWorkItem pending = pending(101L, NotionDatabasePurpose.MEETING, null);
        NotionDatabaseWorkItem retryable = failed(101L, NotionDatabasePurpose.MEETING, "database-created");
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent"))
                .thenReturn(List.of(pending), List.of(retryable));
        when(stateService.claim(101L))
                .thenReturn(
                        creating(101L, NotionDatabasePurpose.MEETING, null),
                        creating(101L, NotionDatabasePurpose.MEETING, "database-created"));
        when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING))
                .thenReturn(new NotionDatabaseResource("database-created", "create-url", List.of()));
        when(notionApiService.retrieveDatabase(WORKSPACE_ID, "database-created"))
                .thenThrow(new NotionApiException(NotionApiFailure.PROVIDER_UNAVAILABLE))
                .thenReturn(new NotionDatabaseResource(
                        "database-created", "https://notion.so/database-created", List.of("data-source-created")));

        NotionDatabaseBootstrapResponse first = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);
        NotionDatabaseBootstrapResponse second = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(stateService).fail(101L, NotionDatabaseFailureCode.PROVIDER_UNAVAILABLE);
        verify(stateService, never()).requireReconciliation(101L);
        verify(notionApiService, times(1)).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING);
        assertThat(first.items().getFirst().status()).isEqualTo(NotionDatabaseItemStatus.FAILED);
        assertThat(second.items().getFirst().status()).isEqualTo(NotionDatabaseItemStatus.EXISTING);
    }

    /** 조정 필요 항목 때문에 순회가 중단되면 독립적인 PENDING 목적도 처리되지 못한다. */
    @Test
    void reconciliationRequiredItemFailsButNextPendingItemContinues() {
        NotionDatabaseWorkItem reconciliation = reconciliationRequired(
                101L, NotionDatabasePurpose.MEETING);
        NotionDatabaseWorkItem next = pending(102L, NotionDatabasePurpose.DAILY_SCRUM, null);
        when(stateService.prepare(WORKSPACE_ID, "canonical-parent")).thenReturn(List.of(reconciliation, next));
        when(stateService.claim(102L))
                .thenReturn(creating(102L, NotionDatabasePurpose.DAILY_SCRUM, null));
        when(notionApiService.createDatabase(WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.DAILY_SCRUM))
                .thenReturn(new NotionDatabaseResource("database-next", "create-url", List.of()));
        when(notionApiService.retrieveDatabase(WORKSPACE_ID, "database-next"))
                .thenReturn(new NotionDatabaseResource(
                        "database-next", "https://notion.so/next", List.of("data-source-next")));

        NotionDatabaseBootstrapResponse response = service.bootstrap(USER_ID, WORKSPACE_ID, PARENT_ID);

        verify(stateService, never()).claim(101L);
        verify(stateService).claim(102L);
        verify(notionApiService, never()).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.MEETING);
        verify(notionApiService).createDatabase(
                WORKSPACE_ID, "canonical-parent", NotionDatabasePurpose.DAILY_SCRUM);
        assertThat(response.items()).extracting(item -> item.status())
                .containsExactly(NotionDatabaseItemStatus.FAILED, NotionDatabaseItemStatus.CREATED);
        assertThat(response.items().getFirst().failureCode())
                .isEqualTo(NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
    }

    private static NotionDatabaseWorkItem pending(
            Long mappingId, NotionDatabasePurpose purpose, String databaseId) {
        return new NotionDatabaseWorkItem(
                mappingId, purpose, NotionDatabaseMappingStatus.PENDING,
                "canonical-parent", databaseId, null, null);
    }

    private static NotionDatabaseWorkItem creating(
            Long mappingId, NotionDatabasePurpose purpose, String databaseId) {
        return new NotionDatabaseWorkItem(
                mappingId, purpose, NotionDatabaseMappingStatus.CREATING,
                "canonical-parent", databaseId, null, null);
    }

    private static NotionDatabaseWorkItem failed(
            Long mappingId, NotionDatabasePurpose purpose, String databaseId) {
        return new NotionDatabaseWorkItem(
                mappingId, purpose, NotionDatabaseMappingStatus.FAILED,
                "canonical-parent", databaseId, null, null);
    }

    private static NotionDatabaseWorkItem reconciliationRequired(
            Long mappingId, NotionDatabasePurpose purpose) {
        return new NotionDatabaseWorkItem(
                mappingId, purpose, NotionDatabaseMappingStatus.RECONCILIATION_REQUIRED,
                "canonical-parent", null, null, null);
    }

}
