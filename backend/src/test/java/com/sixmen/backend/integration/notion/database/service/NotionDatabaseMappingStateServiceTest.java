package com.sixmen.backend.integration.notion.database.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/** Database bootstrap의 짧은 트랜잭션 경계가 중복 외부 작업을 차단하는지 검증한다. */
@ExtendWith(MockitoExtension.class)
class NotionDatabaseMappingStateServiceTest {

    private static final Long WORKSPACE_ID = 7L;
    private static final String PARENT_PAGE_ID = "parent-page";
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-07-29T00:00:00Z"), ZoneOffset.UTC);

    @Mock private WorkspaceRepository workspaceRepository;
    @Mock private NotionDatabaseMappingRepository mappingRepository;

    private NotionDatabaseMappingStateService service;

    @BeforeEach
    void setUp() {
        service = new NotionDatabaseMappingStateService(workspaceRepository, mappingRepository, CLOCK);
    }

    /** 누락 목적을 prepare에서 선점하면 외부 호출 전 중단을 안전하게 복구할 수 없다. */
    @Test
    void prepare_createsMissingMappingsAsPending() {
        stubLockedWorkspace();
        when(mappingRepository.findAllByWorkspaceIdForUpdateOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of());
        stubSavedMappings();

        List<NotionDatabaseWorkItem> workItems = service.prepare(WORKSPACE_ID, PARENT_PAGE_ID);

        verify(workspaceRepository).findByIdForUpdate(WORKSPACE_ID);
        assertThat(workItems).extracting(NotionDatabaseWorkItem::purpose)
                .containsExactly(NotionDatabasePurpose.MEETING, NotionDatabasePurpose.DAILY_SCRUM,
                        NotionDatabasePurpose.DECISION, NotionDatabasePurpose.TROUBLESHOOTING);
        assertThat(workItems).allSatisfy(workItem -> {
            assertThat(workItem.status()).isEqualTo(NotionDatabaseMappingStatus.PENDING);
            assertThat(workItem.parentPageId()).isEqualTo(PARENT_PAGE_ID);
        });
        List<NotionDatabaseMapping> savedMappings = savedMappings();
        assertThat(savedMappings).allSatisfy(mapping -> {
            assertThat(mapping.getWorkspaceId()).isEqualTo(WORKSPACE_ID);
            assertThat(mapping.getStatus()).isEqualTo(NotionDatabaseMappingStatus.PENDING);
        });
        assertThat(savedMappings).extracting(NotionDatabaseMapping::getPurpose)
                .containsExactly(NotionDatabasePurpose.MEETING, NotionDatabasePurpose.DAILY_SCRUM,
                        NotionDatabasePurpose.DECISION, NotionDatabasePurpose.TROUBLESHOOTING);
    }

    /** claim이 FAILED의 databaseId를 지우거나 PENDING/FAILED를 선점하지 않으면 재개 경계가 깨진다. */
    @Test
    void claim_movesPendingAndFailedToCreatingWhileKeepingDatabaseId() {
        NotionDatabaseMapping pending = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, PARENT_PAGE_ID, CLOCK);
        NotionDatabaseMapping failed = failedMapping(NotionDatabasePurpose.DAILY_SCRUM, "database-failed");
        when(mappingRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(pending));
        when(mappingRepository.findByIdForUpdate(102L)).thenReturn(Optional.of(failed));

        NotionDatabaseWorkItem claimedPending = service.claim(101L);
        NotionDatabaseWorkItem claimedFailed = service.claim(102L);

        assertThat(claimedPending.status()).isEqualTo(NotionDatabaseMappingStatus.CREATING);
        assertThat(claimedPending.databaseId()).isNull();
        assertThat(claimedFailed.status()).isEqualTo(NotionDatabaseMappingStatus.CREATING);
        assertThat(claimedFailed.databaseId()).isEqualTo("database-failed");
        assertThat(failed.getFailureCode()).isNull();
        verify(mappingRepository).findByIdForUpdate(101L);
        verify(mappingRepository).findByIdForUpdate(102L);
    }

    /** 기존 매핑과 다른 parent를 허용하면 한 팀의 고정 Database가 여러 페이지로 갈라진다. */
    @Test
    void prepare_rejectsDifferentParentPage() {
        stubLockedWorkspace();
        NotionDatabaseMapping existing = failedMapping(NotionDatabasePurpose.MEETING, null, "other-parent");
        when(mappingRepository.findAllByWorkspaceIdForUpdateOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of(existing));

        assertConflict(() -> service.prepare(WORKSPACE_ID, PARENT_PAGE_ID));

        verify(mappingRepository, never()).saveAllAndFlush(anyList());
    }

    /** 10분 안의 CREATING lease를 만료시키면 두 실행기가 같은 목적을 동시에 처리할 수 있다. */
    @Test
    void prepare_rejectsCreatingWithinTenMinuteLease() {
        stubLockedWorkspace();
        NotionDatabaseMapping creating = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, PARENT_PAGE_ID, CLOCK);
        creating.claim(CLOCK);
        when(mappingRepository.findAllByWorkspaceIdForUpdateOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of(creating));

        assertConflict(() -> service.prepare(WORKSPACE_ID, PARENT_PAGE_ID));

        verify(mappingRepository, never()).saveAllAndFlush(anyList());
    }

    /** databaseId 없이 만료된 선점을 재시도하면 성공 여부가 불명인 POST를 중복 실행할 수 있다. */
    @Test
    void prepare_marksExpiredCreatingWithoutDatabaseIdForReconciliation() {
        Clock pastClock = Clock.fixed(Instant.parse("2026-07-28T23:49:59Z"), ZoneOffset.UTC);
        stubLockedWorkspace();
        NotionDatabaseMapping stale = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, PARENT_PAGE_ID, pastClock);
        stale.claim(pastClock);
        when(mappingRepository.findAllByWorkspaceIdForUpdateOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of(stale));
        stubSavedMappings();

        List<NotionDatabaseWorkItem> workItems = service.prepare(WORKSPACE_ID, PARENT_PAGE_ID);

        assertThat(workItems.getFirst().status())
                .isEqualTo(NotionDatabaseMappingStatus.RECONCILIATION_REQUIRED);
        assertThat(stale.getFailureCode()).isEqualTo(NotionDatabaseFailureCode.CREATE_OUTCOME_UNKNOWN);
        assertThat(stale.getDatabaseId()).isNull();
    }

    /** databaseId가 저장된 만료 선점은 ID를 보존한 FAILED로 풀어 조회부터 재개해야 한다. */
    @Test
    void prepare_releasesExpiredCreatingWithDatabaseIdForRetrieveRetry() {
        Clock pastClock = Clock.fixed(Instant.parse("2026-07-28T23:49:59Z"), ZoneOffset.UTC);
        stubLockedWorkspace();
        NotionDatabaseMapping stale = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, PARENT_PAGE_ID, pastClock);
        stale.claim(pastClock);
        stale.recordDatabaseId("database-resumed", pastClock);
        when(mappingRepository.findAllByWorkspaceIdForUpdateOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of(stale));
        stubSavedMappings();

        List<NotionDatabaseWorkItem> workItems = service.prepare(WORKSPACE_ID, PARENT_PAGE_ID);

        assertThat(workItems.getFirst().status()).isEqualTo(NotionDatabaseMappingStatus.FAILED);
        assertThat(workItems.getFirst().databaseId()).isEqualTo("database-resumed");
        assertThat(stale.getFailureCode()).isEqualTo(NotionDatabaseFailureCode.UNKNOWN_PROVIDER_ERROR);
    }

    /** 무잠금 조회로 되돌아가면 동시 결과 기록의 stale entity가 앞선 databaseId를 덮어쓸 수 있다. */
    @Test
    void stateTransitions_lockMappingBeforeMutation() {
        NotionDatabaseMapping recording = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, PARENT_PAGE_ID, CLOCK);
        recording.claim(CLOCK);
        NotionDatabaseMapping activating = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.DAILY_SCRUM, PARENT_PAGE_ID, CLOCK);
        activating.claim(CLOCK);
        activating.recordDatabaseId("database-active", CLOCK);
        NotionDatabaseMapping failing = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.DECISION, PARENT_PAGE_ID, CLOCK);
        failing.claim(CLOCK);
        when(mappingRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(recording));
        when(mappingRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(activating));
        when(mappingRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(failing));

        service.recordDatabaseId(1L, "database-recorded");
        service.activate(2L, "data-source", "https://notion.so/database-active");
        service.fail(3L, NotionDatabaseFailureCode.NETWORK_ERROR);

        verify(mappingRepository).findByIdForUpdate(1L);
        verify(mappingRepository).findByIdForUpdate(2L);
        verify(mappingRepository).findByIdForUpdate(3L);
        verifyNoInteractions(workspaceRepository);
        assertThat(recording.getDatabaseId()).isEqualTo("database-recorded");
        assertThat(activating.getStatus()).isEqualTo(NotionDatabaseMappingStatus.ACTIVE);
        assertThat(failing.getStatus()).isEqualTo(NotionDatabaseMappingStatus.FAILED);
    }

    @SuppressWarnings("unchecked")
    private List<NotionDatabaseMapping> savedMappings() {
        var captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(mappingRepository).saveAllAndFlush(captor.capture());
        return captor.getValue();
    }

    private void stubSavedMappings() {
        when(mappingRepository.saveAllAndFlush(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void stubLockedWorkspace() {
        when(workspaceRepository.findByIdForUpdate(WORKSPACE_ID)).thenReturn(Optional.of(mock(Workspace.class)));
    }

    private static NotionDatabaseMapping failedMapping(NotionDatabasePurpose purpose, String databaseId) {
        return failedMapping(purpose, databaseId, PARENT_PAGE_ID);
    }

    private static NotionDatabaseMapping failedMapping(
            NotionDatabasePurpose purpose, String databaseId, String parentPageId) {
        NotionDatabaseMapping mapping = NotionDatabaseMapping.create(WORKSPACE_ID, purpose, parentPageId, CLOCK);
        mapping.claim(CLOCK);
        if (databaseId != null) {
            mapping.recordDatabaseId(databaseId, CLOCK);
        }
        mapping.fail(NotionDatabaseFailureCode.NETWORK_ERROR, CLOCK);
        return mapping;
    }

    private static void assertConflict(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOf(BusinessException.class)
                .extracting("status").isEqualTo(HttpStatus.CONFLICT);
    }
}
