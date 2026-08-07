package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.WorkspaceMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, Long> {

    boolean existsByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    List<WorkspaceMember> findAllByUserId(Long userId);

    Optional<WorkspaceMember> findByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    List<WorkspaceMember> findAllByWorkspaceId(Long workspaceId);

    long countByWorkspaceId(Long workspaceId);

    void deleteAllByWorkspaceId(Long workspaceId);

    void deleteAllByUserId(Long userId);
    /** workspace의 대표 멤버 1명. Jira 팀 토큰으로 API를 호출할 때 principal(userId)이 필요하다. */
    Optional<WorkspaceMember> findFirstByWorkspaceId(Long workspaceId);

}
