package com.sixmen.backend.workspace.service;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import com.sixmen.backend.workspace.domain.WorkspaceStatus;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse.WorkspaceSummary;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용자의 진입 단계별 워크스페이스 액세스 상태(참여 중, 참여 가능, 팀장 연결 대기 중, 프로젝트 없음)를 조회하는 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceAccessService {

    private static final String INSTANCE_ID = "lab.ssafy.com";
    private static final String STATUS_JOINED = "JOINED";
    private static final String STATUS_JOIN_AVAILABLE = "JOIN_AVAILABLE";
    private static final String STATUS_PROJECT_OWNER_CONNECTION_PENDING = "PROJECT_OWNER_CONNECTION_PENDING";
    private static final String STATUS_NO_GITLAB_PROJECT = "NO_GITLAB_PROJECT";

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final UserToolAccountRepository accountRepository;

    /**
     * 사용자의 워크스페이스 참여 및 진입 상태를 판단하고 해당 워크스페이스 목록 요약을 반환한다.
     *
     * @param userId 사용자 ID
     * @return 액세스 상태 구분값 및 워크스페이스 요약 목록
     */
    public WorkspaceAccessResponse getAccess(Long userId) {
        List<WorkspaceMember> memberships = memberRepository.findAllByUserId(userId);
        if (!memberships.isEmpty()) {
            return new WorkspaceAccessResponse(STATUS_JOINED, joinedSummaries(memberships));
        }

        Optional<UserToolAccount> account = accountRepository
                .findByUserIdAndProviderAndInstanceId(userId, ToolProvider.GITLAB, INSTANCE_ID);
        if (account.isEmpty()) {
            return new WorkspaceAccessResponse(STATUS_NO_GITLAB_PROJECT, List.of());
        }

        List<WorkspaceMemberCandidate> candidates = candidateRepository.findAllByProviderAndInstanceIdAndProviderUserId(
                ToolProvider.GITLAB, INSTANCE_ID, account.get().getProviderUserId());
        if (candidates.isEmpty()) {
            return new WorkspaceAccessResponse(STATUS_PROJECT_OWNER_CONNECTION_PENDING, List.of());
        }

        return new WorkspaceAccessResponse(STATUS_JOIN_AVAILABLE, candidateSummaries(candidates));
    }

    /**
     * 사용자가 참여 중인 워크스페이스 목록을 반환한다.
     *
     * <p>{@link #getAccess(Long)}는 온보딩 단계 판별이 목적이라 참여 중이 아닐 때 후보 목록을
     * 함께 반환한다. 이 메서드는 실제 멤버십만 다루므로 워크스페이스 전환 화면에 쓴다.
     *
     * @param userId 사용자 ID
     * @return 참여 중인 워크스페이스 요약 목록 (역할 및 종료 여부 포함)
     */
    public List<WorkspaceSummary> getJoinedWorkspaces(Long userId) {
        return joinedSummaries(memberRepository.findAllByUserId(userId));
    }

    private List<WorkspaceSummary> joinedSummaries(List<WorkspaceMember> memberships) {
        Map<Long, Workspace> workspaces = workspacesById(
                memberships.stream().map(WorkspaceMember::getWorkspaceId).toList());
        return memberships.stream()
                .map(member -> {
                    Workspace workspace = workspaces.get(member.getWorkspaceId());
                    boolean readonly = workspace.getStatus() == WorkspaceStatus.ENDED;
                    return new WorkspaceSummary(workspace.getId(), workspace.getName(), member.getRole().name(), readonly);
                })
                .toList();
    }

    private List<WorkspaceSummary> candidateSummaries(List<WorkspaceMemberCandidate> candidates) {
        Map<Long, Workspace> workspaces = workspacesById(
                candidates.stream().map(WorkspaceMemberCandidate::getWorkspaceId).toList());
        return candidates.stream()
                .map(candidate -> {
                    Workspace workspace = workspaces.get(candidate.getWorkspaceId());
                    return new WorkspaceSummary(workspace.getId(), workspace.getName(), null, false);
                })
                .toList();
    }

    private Map<Long, Workspace> workspacesById(List<Long> workspaceIds) {
        return workspaceRepository.findAllById(workspaceIds).stream()
                .collect(Collectors.toMap(Workspace::getId, Function.identity()));
    }
}
