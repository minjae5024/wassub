package com.sixmen.backend.workspace.service;

import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceStatus;
import com.sixmen.backend.workspace.dto.JoinWorkspaceResponse;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException;
import com.sixmen.backend.workspace.exception.WorkspaceMembershipException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 후보로 등록된 사용자의 워크스페이스 참여(Join) 처리 서비스.
 */
@Service
@RequiredArgsConstructor
public class WorkspaceMembershipService {

    private static final String INSTANCE_ID = "lab.ssafy.com";

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final UserToolAccountRepository accountRepository;
    private final UserRepository userRepository;

    /**
     * 사용자를 워크스페이스 팀원(MEMBER)으로 참여 처리한다.
     * <p>워크스페이스 종료 여부, 기존 참여 여부, 후보(Candidate) 등록 여부를 순차적으로 검증한다.
     *
     * @param userId      참여 신청 사용자 ID
     * @param workspaceId 참여할 워크스페이스 ID
     * @return 워크스페이스 참여 결과 (워크스페이스 ID, 역할, 참여일시)
     */
    @Transactional
    public JoinWorkspaceResponse join(Long userId, Long workspaceId) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("워크스페이스를 찾을 수 없습니다."));
        if (workspace.getStatus() == WorkspaceStatus.ENDED) {
            throw new WorkspaceMembershipException(Reason.WORKSPACE_ENDED, "workspace " + workspaceId + " has ended");
        }
        if (memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new WorkspaceMembershipException(Reason.ALREADY_MEMBER,
                    "user " + userId + " already joined workspace " + workspaceId);
        }

        UserToolAccount account = accountRepository
                .findByUserIdAndProviderAndInstanceId(userId, ToolProvider.GITLAB, INSTANCE_ID)
                .orElseThrow(() -> new WorkspaceMembershipException(Reason.NOT_CANDIDATE,
                        "user " + userId + " has no linked GitLab account"));
        if (!candidateRepository.existsByWorkspaceIdAndProviderAndProviderUserId(
                workspaceId, ToolProvider.GITLAB, account.getProviderUserId())) {
            throw new WorkspaceMembershipException(Reason.NOT_CANDIDATE,
                    "user " + userId + " is not a candidate of workspace " + workspaceId);
        }

        User user = userRepository.findById(userId).orElseThrow(InvalidTokenException::new);
        WorkspaceMember member = memberRepository.save(WorkspaceMember.member(workspace, user));

        return new JoinWorkspaceResponse(workspaceId, member.getRole().name(), member.getJoinedAt());
    }
}
