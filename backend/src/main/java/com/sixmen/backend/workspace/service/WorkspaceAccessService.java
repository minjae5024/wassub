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
