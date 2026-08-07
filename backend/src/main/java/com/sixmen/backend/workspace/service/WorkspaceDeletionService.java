package com.sixmen.backend.workspace.service;

import com.sixmen.backend.integration.gitlab.client.GitLabApiClient;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 워크스페이스를 삭제하고 연동된 외부 자원(GitLab PAT/웹훅) 및 민감 정보를 함께 정리하는 서비스.
 *
 * <p>GitLab 정리를 DB 삭제보다 먼저 수행한다. 순서를 뒤집으면 PAT 복호화 수단이 사라져
 * GitLab에 유효한 토큰이 영구히 남는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceDeletionService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final WorkspaceDataEraser dataEraser;
    private final GitLabApiClient gitLabApiClient;
    private final OAuthTokenCipher cipher;
    private final List<WorkspaceResourceCleaner> cleaners;

    /**
     * 워크스페이스를 삭제한다. OWNER만 호출할 수 있다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 삭제할 워크스페이스 ID
     */
    public void delete(Long userId, Long workspaceId) {
        requireOwner(userId, workspaceId);
        releaseGitLabResources(workspaceId);
        releaseToolResources(workspaceId);
        dataEraser.erase(workspaceId);
    }

    /**
     * 도구 연동(Jira 웹훅·Notion 토큰 등)의 외부 자원을 회수한다. GitLab PAT와 달리 <b>best-effort</b>다
     * — 하나가 실패해도 로그만 남기고 삭제를 계속한다. 사용자가 삭제하려는데 외부 API 장애로 막히면
     * 안 되고, 남은 웹훅/토큰은 수명이 짧거나 우리가 더는 보관하지 않기 때문이다.
     */
    private void releaseToolResources(Long workspaceId) {
        for (WorkspaceResourceCleaner cleaner : cleaners) {
            try {
                cleaner.releaseExternal(workspaceId);
            } catch (RuntimeException exception) {
                log.warn("Tool resource release failed (continuing deletion): cleaner={}, workspaceId={}",
                        cleaner.getClass().getSimpleName(), workspaceId, exception);
            }
        }
    }

    private void requireOwner(Long userId, Long workspaceId) {
        if (!workspaceRepository.existsById(workspaceId)) {
            throw new WorkspaceDeletionException(Reason.WORKSPACE_NOT_FOUND);
        }
        boolean owner = memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .map(member -> member.getRole() == WorkspaceRole.OWNER)
                .orElse(false);
        if (!owner) {
            throw new WorkspaceDeletionException(Reason.NOT_OWNER);
        }
    }

    /**
     * GitLab에 등록된 웹훅과 PAT를 회수한다.
     *
     * <p>웹훅을 먼저 지운다. PAT를 먼저 회수하면 웹훅 삭제에 쓸 인증 수단을 잃는다.
     */
    private void releaseGitLabResources(Long workspaceId) {
        for (WorkspaceToolConnection connection : connectionRepository.findAllByWorkspaceId(workspaceId)) {
            if (connection.getProvider() != ToolProvider.GITLAB
                    || connection.getEncryptedAccessToken() == null) {
                continue;
            }
            try {
                String accessToken = cipher.decrypt(connection.getEncryptedAccessToken());
                long projectId = Long.parseLong(connection.getExternalProjectId());
                if (connection.getGitlabWebhookId() != null) {
                    gitLabApiClient.deleteProjectHook(accessToken, projectId, connection.getGitlabWebhookId());
                }
                if (connection.getAccessTokenId() != null) {
                    gitLabApiClient.revokeProjectAccessToken(accessToken, projectId, connection.getAccessTokenId());
                }
            } catch (RuntimeException exception) {
                log.warn("GitLab cleanup failed before workspace deletion: workspaceId={}", workspaceId, exception);
                throw new WorkspaceDeletionException(Reason.GITLAB_CLEANUP_FAILED, exception);
            }
        }
    }

    /**
     * 사용자가 OWNER인 워크스페이스 목록을 반환한다. 회원 탈퇴 가능 여부 판단에 사용한다.
     *
     * @param userId 사용자 ID
     * @return OWNER 권한을 가진 워크스페이스 ID 목록
     */
    @Transactional(readOnly = true)
    public List<Long> ownedWorkspaceIds(Long userId) {
        return memberRepository.findAllByUserId(userId).stream()
                .filter(member -> member.getRole() == WorkspaceRole.OWNER)
                .map(WorkspaceMember::getWorkspaceId)
                .toList();
    }
}
