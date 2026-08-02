package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceToolConnectionRepository extends JpaRepository<WorkspaceToolConnection, Long> {

    boolean existsByProviderAndInstanceIdAndExternalProjectId(
            ToolProvider provider, String instanceId, String externalProjectId);

    Optional<WorkspaceToolConnection> findByWorkspaceIdAndProvider(Long workspaceId, ToolProvider provider);

    Optional<WorkspaceToolConnection> findByProviderAndInstanceIdAndExternalProjectId(
            ToolProvider provider, String instanceId, String externalProjectId);

    List<WorkspaceToolConnection> findAllByWorkspaceId(Long workspaceId);

    void deleteAllByWorkspaceId(Long workspaceId);
}
