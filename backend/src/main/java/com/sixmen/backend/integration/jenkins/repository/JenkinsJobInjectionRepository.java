package com.sixmen.backend.integration.jenkins.repository;

import com.sixmen.backend.integration.jenkins.domain.JenkinsJobInjection;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JenkinsJobInjectionRepository extends JpaRepository<JenkinsJobInjection, Long> {

    List<JenkinsJobInjection> findByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceIdAndJobFullNameIn(Long workspaceId, Collection<String> jobFullNames);

    /** 연동 해제 시 주입 기록도 함께 정리한다. */
    void deleteByWorkspaceId(Long workspaceId);
}
