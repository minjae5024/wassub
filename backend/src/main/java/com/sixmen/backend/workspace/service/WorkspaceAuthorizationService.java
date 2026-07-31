package com.sixmen.backend.workspace.service;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Workspace 도구 연결에서 공통으로 사용하는 멤버십과 관리 권한 경계다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceAuthorizationService {

    private final WorkspaceMemberRepository memberRepository;

    public WorkspaceMember requireMember(Long userId, Long workspaceId) {
        return memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.FORBIDDEN,
                        "Workspace 멤버만 접근할 수 있습니다."
                ));
    }

    public WorkspaceMember requireOwner(Long userId, Long workspaceId) {
        WorkspaceMember member = requireMember(userId, workspaceId);
        if (member.getRole() != WorkspaceRole.OWNER) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "Workspace OWNER만 관리할 수 있습니다."
            );
        }
        return member;
    }
}
