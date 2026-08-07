package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraWebhookClient;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.repository.JiraIssueEventRepository;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.workspace.service.WorkspaceResourceCleaner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스 삭제 시 Jira 자원을 정리한다.
 *
 * <p>외부: Atlassian에 등록한 동적 웹훅을 해제한다(폴백 폴링이 있어 실패해도 무방).
 * 로컬: 팀 연결(암호화 토큰·웹훅 토큰)과 활동 이벤트 로그를 제거한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JiraWorkspaceCleaner implements WorkspaceResourceCleaner {

    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final JiraIssueEventRepository issueEventRepository;
    private final JiraWorkspaceConnectionService connectionService;
    private final JiraWebhookClient webhookClient;

    @Override
    public void releaseExternal(Long workspaceId) {
        JiraWorkspaceConnection connection = connectionRepository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null || connection.getWebhookId() == null) {
            return;
        }
        Long webhookId = parseWebhookId(connection.getWebhookId());
        if (webhookId == null) {
            return;
        }
        // accessContextForWorkspace가 만료 임박 토큰을 먼저 갱신한다. 실패(미연동 등)는 호출부가 잡는다.
        JiraAccessContext context = connectionService.accessContextForWorkspace(workspaceId);
        webhookClient.delete(context, webhookId);
    }

    // Why: 이벤트 로그·연결 행 두 삭제를 한 트랜잭션으로 묶는다. 기존 호출부(WorkspaceDataEraser.erase)는
    // 이미 트랜잭션 안이라 REQUIRES로 join되고, 연동 해제(disconnect)가 단독 호출할 때는 새 트랜잭션이 된다.
    @Override
    @Transactional
    public void eraseData(Long workspaceId) {
        issueEventRepository.deleteAllByWorkspaceId(workspaceId);
        connectionRepository.deleteByWorkspaceId(workspaceId);
    }

    private Long parseWebhookId(String webhookId) {
        try {
            return Long.valueOf(webhookId);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
