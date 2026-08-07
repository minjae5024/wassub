package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.repository.JenkinsConnectionRepository;
import com.sixmen.backend.workspace.service.WorkspaceResourceCleaner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 워크스페이스 삭제 시 Jenkins 연동 행(암호화 API Key·웹훅 시크릿)을 제거한다.
 *
 * <p>Jenkins 쪽 Credential 원격 삭제는 하지 않는다 — {@link JenkinsConnectionService#disconnect}와
 * 동일한 MVP 방침이다(추가 호출·실패 처리 비용 회피, 필요 시 사용자가 직접 삭제).
 */
@Component
@RequiredArgsConstructor
public class JenkinsWorkspaceCleaner implements WorkspaceResourceCleaner {

    private final JenkinsConnectionRepository connectionRepository;

    @Override
    public void eraseData(Long workspaceId) {
        connectionRepository.deleteByWorkspaceId(workspaceId);
    }
}
