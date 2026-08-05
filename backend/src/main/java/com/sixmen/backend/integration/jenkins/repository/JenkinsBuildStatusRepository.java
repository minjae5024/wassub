package com.sixmen.backend.integration.jenkins.repository;

import com.sixmen.backend.integration.jenkins.domain.JenkinsBuildStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JenkinsBuildStatusRepository extends JpaRepository<JenkinsBuildStatus, Long> {

    Optional<JenkinsBuildStatus> findByWorkspaceIdAndJobFullName(Long workspaceId, String jobFullName);

    List<JenkinsBuildStatus> findByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceId(Long workspaceId);
}
