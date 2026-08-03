package com.sixmen.backend.integration.notion.service;

import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.workspace.service.WorkspaceResourceCleaner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 워크스페이스 삭제 시 Notion 자원을 정리한다.
 *
 * <p>외부: 저장된 access token을 Notion에 revoke하고 연결 행을 지운다({@link NotionConnectionDisconnectService}).
 * 로컬: 템플릿·Database 매핑·페이지 스냅샷({@link NotionWorkspaceResourceResetService})과 문서 생성 이력을
 * 제거하고, revoke가 실패해도 암호화 토큰 행이 남지 않도록 연결 행 삭제를 한 번 더 보장한다.
 */
@Component
@RequiredArgsConstructor
public class NotionWorkspaceCleaner implements WorkspaceResourceCleaner {

    private final NotionConnectionDisconnectService disconnectService;
    private final NotionWorkspaceResourceResetService resourceResetService;
    private final NotionDocumentCreationRepository documentCreationRepository;
    private final NotionConnectionRepository connectionRepository;

    @Override
    public void releaseExternal(Long workspaceId) {
        // 토큰 revoke + 연결 행 삭제(멱등). 실패는 호출부가 잡아 로그만 남긴다.
        disconnectService.disconnect(workspaceId);
    }

    @Override
    public void eraseData(Long workspaceId) {
        resourceResetService.reset(workspaceId);
        documentCreationRepository.deleteAllByWorkspaceIdInBulk(workspaceId);
        // revoke가 실패해 연결 행이 남았을 수 있으므로 여기서 확실히 제거한다(로컬 토큰 잔존 방지).
        connectionRepository.deleteByServiceWorkspaceId(workspaceId);
    }
}
