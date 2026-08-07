package com.sixmen.backend.integration.jenkins.repository;

import com.sixmen.backend.integration.jenkins.domain.JenkinsConnection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JenkinsConnectionRepository extends JpaRepository<JenkinsConnection, Long> {

    Optional<JenkinsConnection> findByWorkspaceId(Long workspaceId);

    boolean existsByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceId(Long workspaceId);
}
