package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.WorkspaceTodo;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceTodoRepository extends JpaRepository<WorkspaceTodo, Long> {

    List<WorkspaceTodo> findAllByWorkspaceIdOrderBySortOrderAscIdAsc(Long workspaceId);

    long countByWorkspaceId(Long workspaceId);

    void deleteAllByWorkspaceId(Long workspaceId);
}
