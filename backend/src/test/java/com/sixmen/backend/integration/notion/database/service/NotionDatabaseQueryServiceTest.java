package com.sixmen.backend.integration.notion.database.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseFailureCode;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemStatus;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Notion Database 조회는 provider 호출 없이 저장된 팀 매핑만 반환해야 한다. */
@ExtendWith(MockitoExtension.class)
class NotionDatabaseQueryServiceTest {

    private static final Long USER_ID = 3L;
    private static final Long WORKSPACE_ID = 7L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-07-30T00:00:00Z"), ZoneOffset.UTC);

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionDatabaseMappingRepository mappingRepository;

    private NotionDatabaseQueryService service;

    @BeforeEach
    void setUp() {
        service = new NotionDatabaseQueryService(authorizationService, mappingRepository);
    }

    /** MEMBER가 저장된 활성 및 실패 매핑의 API 표현을 조회할 수 있어야 한다. */
    @Test
    void list_memberMapsPersistedActiveAndFailedMappings() {
        NotionDatabaseMapping active = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, "parent-page-id", CLOCK);
        active.claim(CLOCK);
        active.recordDatabaseId("database-meeting", CLOCK);
        active.activate("data-source-meeting", "https://notion.so/database-meeting", CLOCK);
        NotionDatabaseMapping failed = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.DAILY_SCRUM, "parent-page-id", CLOCK);
        failed.claim(CLOCK);
        failed.fail(NotionDatabaseFailureCode.FORBIDDEN, CLOCK);
        when(mappingRepository.findAllByWorkspaceIdOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of(active, failed));

        var result = service.list(USER_ID, WORKSPACE_ID);

        verify(authorizationService).requireMember(USER_ID, WORKSPACE_ID);
        assertThat(result).extracting(item -> item.purpose())
                .containsExactly(NotionDatabasePurpose.MEETING, NotionDatabasePurpose.DAILY_SCRUM);
        assertThat(result.get(0))
                .extracting(item -> item.notionDatabaseId(), item -> item.notionDataSourceId(),
                        item -> item.notionUrl(), item -> item.status(), item -> item.failureCode())
                .containsExactly("database-meeting", "data-source-meeting", "https://notion.so/database-meeting",
                        NotionDatabaseItemStatus.EXISTING, null);
        assertThat(result.get(1))
                .extracting(item -> item.status(), item -> item.failureCode())
                .containsExactly(NotionDatabaseItemStatus.FAILED, NotionDatabaseFailureCode.FORBIDDEN);
    }

    /** bootstrap 전에는 매핑이 없으므로 MEMBER 조회가 정상적인 빈 목록을 반환해야 한다. */
    @Test
    void list_memberReceivesEmptyResultBeforeBootstrap() {
        when(mappingRepository.findAllByWorkspaceIdOrderByPurpose(WORKSPACE_ID)).thenReturn(List.of());

        var result = service.list(USER_ID, WORKSPACE_ID);

        verify(authorizationService).requireMember(USER_ID, WORKSPACE_ID);
        assertThat(result).isEmpty();
    }
}
