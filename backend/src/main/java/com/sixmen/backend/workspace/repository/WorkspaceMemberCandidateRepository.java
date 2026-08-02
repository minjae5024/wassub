package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceMemberCandidate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceMemberCandidateRepository extends JpaRepository<WorkspaceMemberCandidate, Long> {

    boolean existsByWorkspaceIdAndProviderAndProviderUserId(
            Long workspaceId, ToolProvider provider, String providerUserId);

    List<WorkspaceMemberCandidate> findAllByProviderAndInstanceIdAndProviderUserId(
            ToolProvider provider, String instanceId, String providerUserId);

    void deleteAllByWorkspaceId(Long workspaceId);

    void deleteAllByProviderAndProviderUserId(ToolProvider provider, String providerUserId);
}
