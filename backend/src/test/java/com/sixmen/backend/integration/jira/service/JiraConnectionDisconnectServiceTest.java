package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class JiraConnectionDisconnectServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long WORKSPACE_ID = 5L;

    @Mock
    private JiraWorkspaceConnectionService connectionService;
    @Mock
    private WorkspaceAuthorizationService authorizationService;
    @Mock
    private JiraWorkspaceConnectionRepository connectionRepository;
    @Mock
    private JiraWorkspaceCleaner cleaner;

    @InjectMocks
    private JiraConnectionDisconnectService service;

    @Test
    @DisplayName("OWNER가 해제하면 웹훅 삭제 후 로컬 데이터를 삭제한다(순서 보장)")
    void ownerDisconnectReleasesWebhookThenErasesData() {
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(Optional.of(mock(JiraWorkspaceConnection.class)));

        service.disconnect(USER_ID);

        verify(authorizationService).requireOwner(USER_ID, WORKSPACE_ID);
        InOrder order = inOrder(cleaner);
        order.verify(cleaner).releaseExternal(WORKSPACE_ID);
        order.verify(cleaner).eraseData(WORKSPACE_ID);
    }

    @Test
    @DisplayName("OWNER가 아니면 403을 던지고 아무 것도 삭제하지 않는다")
    void nonOwnerIsRejected() {
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        doThrow(new BusinessException(HttpStatus.FORBIDDEN, "Workspace OWNER만 관리할 수 있습니다."))
                .when(authorizationService).requireOwner(USER_ID, WORKSPACE_ID);

        assertThatThrownBy(() -> service.disconnect(USER_ID))
                .isInstanceOf(BusinessException.class);

        verify(cleaner, never()).releaseExternal(anyLong());
        verify(cleaner, never()).eraseData(anyLong());
    }

    @Test
    @DisplayName("이미 해제된 상태면 외부 호출·삭제 없이 멱등 종료한다")
    void alreadyDisconnectedIsIdempotent() {
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID)).thenReturn(Optional.empty());

        service.disconnect(USER_ID);

        verify(cleaner, never()).releaseExternal(anyLong());
        verify(cleaner, never()).eraseData(anyLong());
    }

    @Test
    @DisplayName("웹훅 삭제가 실패해도 로컬 데이터는 계속 삭제한다(best-effort)")
    void webhookReleaseFailureStillErasesData() {
        when(connectionService.resolveWorkspaceId(USER_ID)).thenReturn(WORKSPACE_ID);
        when(connectionRepository.findByWorkspaceId(WORKSPACE_ID))
                .thenReturn(Optional.of(mock(JiraWorkspaceConnection.class)));
        doThrow(new RuntimeException("webhook delete failed"))
                .when(cleaner).releaseExternal(WORKSPACE_ID);

        service.disconnect(USER_ID);

        verify(cleaner).eraseData(WORKSPACE_ID);
    }
}
