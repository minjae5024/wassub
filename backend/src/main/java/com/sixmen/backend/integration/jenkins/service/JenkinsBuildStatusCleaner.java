package com.sixmen.backend.integration.jenkins.service;

import com.sixmen.backend.integration.jenkins.repository.JenkinsBuildStatusRepository;
import com.sixmen.backend.workspace.service.WorkspaceResourceCleaner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 워크스페이스 삭제 시 job별 최근 빌드 상태 행을 제거한다.
 *
 * <p>{@code jenkins_build_statuses}는 워크스페이스 단위로 보관되지만 외부에서 관측된 사실이라
 * 연동 정보와 별도 테이블에 있다(ADR-0014 결정 3). 지우지 않으면 삭제된 워크스페이스의 빌드
 * 결과가 남는다.
 *
 * <p>{@link JenkinsWorkspaceCleaner}(연동 행 담당)와 별도 구현체로 둔다 — 인터페이스가 구현체
 * 추가만으로 확장되도록 설계돼 있어 기존 클래스를 고치지 않는다. 외부 호출이 없으므로
 * {@code releaseExternal}은 기본 구현을 쓴다.
 */
@Component
@RequiredArgsConstructor
public class JenkinsBuildStatusCleaner implements WorkspaceResourceCleaner {

    private final JenkinsBuildStatusRepository buildStatusRepository;

    @Override
    public void eraseData(Long workspaceId) {
        buildStatusRepository.deleteByWorkspaceId(workspaceId);
    }
}
