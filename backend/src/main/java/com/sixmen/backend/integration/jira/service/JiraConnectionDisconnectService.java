package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Jira 팀(workspace) 연동 해제. <b>OWNER만</b> 수행하며 팀 연결을 되돌릴 수 없이 삭제한다.
 *
 * <p>연동이 팀 단위(사용자 ∈ 1 workspace)이므로 요청자의 workspace를 해석해 그 팀 연결을 지운다.
 * 해제는 팀원 전원의 Jira 위젯을 끊는 파괴적 작업이라 워크스페이스 삭제·Notion 해제와 동일하게
 * OWNER 권한을 요구한다.
 *
 * <p><b>순서 제약</b>: Atlassian 동적 웹훅을 먼저 삭제하고(토큰이 살아 있어야 삭제가 인증된다),
 * 로컬 연결 행을 나중에 지운다. 웹훅 삭제는 실패해도 무방하므로(폴백 폴링이 있어 유령 웹훅은 곧
 * 만료·정리된다) best-effort로 삼키고 로컬 삭제를 계속한다.
 *
 * <p><b>토큰 revoke는 하지 않는다</b> — Atlassian grant를 폐기하는 호출 경로가 코드에 없다. 우리
 * DB의 암호화 토큰·웹훅 상태만 삭제한다(decisions-later.md 참조).
 *
 * <p>오케스트레이터라 클래스에 트랜잭션을 걸지 않는다. 외부 호출(웹훅 삭제)을 트랜잭션 밖에서
 * 수행하고, 로컬 삭제는 {@link JiraWorkspaceCleaner#eraseData}가 자체 트랜잭션으로 원자적으로 지운다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraConnectionDisconnectService {

    private final JiraWorkspaceConnectionService connectionService;
    private final WorkspaceAuthorizationService authorizationService;
    private final JiraWorkspaceConnectionRepository connectionRepository;
    private final JiraWorkspaceCleaner cleaner;

    /** 요청자의 팀 Jira 연결을 해제한다. 이미 해제된 경우엔 아무 것도 하지 않는다(멱등). */
    public void disconnect(Long userId) {
        Long workspaceId = connectionService.resolveWorkspaceId(userId);
        authorizationService.requireOwner(userId, workspaceId);

        if (connectionRepository.findByWorkspaceId(workspaceId).isEmpty()) {
            return;
        }

        try {
            cleaner.releaseExternal(workspaceId);
        } catch (RuntimeException e) {
            log.warn("Jira 웹훅 해제에 실패했습니다. 로컬 연결은 계속 삭제합니다. workspaceId={}", workspaceId, e);
        }
        cleaner.eraseData(workspaceId);
    }
}
