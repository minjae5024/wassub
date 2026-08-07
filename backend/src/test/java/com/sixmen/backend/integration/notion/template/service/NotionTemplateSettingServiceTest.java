package com.sixmen.backend.integration.notion.template.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingRequest;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingResponse;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotionTemplateSettingServiceTest {

    private static final Long USER_ID = 10L;
    private static final Long WORKSPACE_ID = 7L;

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionTemplateSettingRepository settingRepository;
    @Mock private NotionDatabaseMappingRepository mappingRepository;

    private NotionTemplateSettingService service;

    @BeforeEach
    void setUp() {
        service = new NotionTemplateSettingService(authorizationService, settingRepository, mappingRepository);
    }

    @Test
    void 목록은_멤버에게_저장된_템플릿만_반환한다() {
        NotionTemplateSetting meeting = NotionTemplateSetting.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, 21L, "회의", "# 회의");
        when(settingRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of(meeting));

        List<NotionTemplateSettingResponse> responses = service.list(USER_ID, WORKSPACE_ID);

        verify(authorizationService).requireMember(USER_ID, WORKSPACE_ID);
        assertThat(responses).extracting(NotionTemplateSettingResponse::purpose)
                .containsExactly(NotionDatabasePurpose.MEETING);
    }

    @Test
    void 저장_전_목록은_빈_배열이다() {
        when(settingRepository.findAllByWorkspaceId(WORKSPACE_ID)).thenReturn(List.of());

        assertThat(service.list(USER_ID, WORKSPACE_ID)).isEmpty();
    }

    @Test
    void MEMBER는_ACTIVE_매핑으로_템플릿을_저장한다() {
        NotionDatabaseMapping mapping = activeMapping();
        when(mappingRepository.findByWorkspaceIdAndPurposeForUpdate(WORKSPACE_ID, NotionDatabasePurpose.MEETING))
                .thenReturn(Optional.of(mapping));
        when(settingRepository.findByWorkspaceIdAndPurpose(WORKSPACE_ID, NotionDatabasePurpose.MEETING))
                .thenReturn(Optional.empty());
        when(settingRepository.save(any(NotionTemplateSetting.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        NotionTemplateSettingRequest request = new NotionTemplateSettingRequest(
                NotionDatabasePurpose.MEETING, " 회의 템플릿 ", "\n# 회의\n");

        NotionTemplateSettingResponse response = service.update(USER_ID, WORKSPACE_ID, request);

        verify(authorizationService).requireMember(USER_ID, WORKSPACE_ID);
        verify(authorizationService, never()).requireOwner(any(), any());
        verify(mappingRepository).findByWorkspaceIdAndPurposeForUpdate(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING);
        ArgumentCaptor<NotionTemplateSetting> captor = ArgumentCaptor.forClass(NotionTemplateSetting.class);
        verify(settingRepository).save(captor.capture());
        assertThat(captor.getValue().getDatabaseMappingId()).isEqualTo(mapping.getId());
        assertThat(response.title()).isEqualTo("회의 템플릿");
        assertThat(response.markdown()).isEqualTo("\n# 회의\n");
    }

    @Test
    void ACTIVE_매핑이_없으면_충돌로_저장을_거절한다() {
        when(mappingRepository.findByWorkspaceIdAndPurposeForUpdate(WORKSPACE_ID, NotionDatabasePurpose.MEETING))
                .thenReturn(Optional.empty());
        NotionTemplateSettingRequest request = new NotionTemplateSettingRequest(
                NotionDatabasePurpose.MEETING, "회의 템플릿", "# 회의");

        assertThatThrownBy(() -> service.update(USER_ID, WORKSPACE_ID, request))
                .isInstanceOf(BusinessException.class)
                .extracting("status").isEqualTo(HttpStatus.CONFLICT);

        verify(settingRepository, never()).save(any());
    }

    private NotionDatabaseMapping activeMapping() {
        NotionDatabaseMapping mapping = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, "parent", Clock.systemUTC());
        mapping.claim(Clock.systemUTC());
        mapping.recordDatabaseId("database", Clock.systemUTC());
        mapping.activate("data-source", "https://www.notion.so/database", Clock.systemUTC());
        ReflectionTestUtils.setField(mapping, "id", 21L);
        return mapping;
    }
}
