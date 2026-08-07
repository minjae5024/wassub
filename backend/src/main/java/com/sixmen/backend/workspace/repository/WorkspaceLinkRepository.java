package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.WorkspaceLink;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceLinkRepository extends JpaRepository<WorkspaceLink, Long> {

    List<WorkspaceLink> findAllByWorkspaceIdOrderBySortOrderAscIdAsc(Long workspaceId);

    long countByWorkspaceId(Long workspaceId);

    /** 워크스페이스 삭제 시 종속 링크를 함께 제거한다. */
    void deleteAllByWorkspaceId(Long workspaceId);
}
