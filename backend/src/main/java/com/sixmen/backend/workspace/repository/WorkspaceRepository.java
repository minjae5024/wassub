package com.sixmen.backend.workspace.repository;

import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.domain.WorkspaceStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkspaceRepository extends JpaRepository<Workspace, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select workspace from Workspace workspace where workspace.id = :id")
    Optional<Workspace> findByIdForUpdate(@Param("id") Long id);

    Optional<Workspace> findByAgentToken(String agentToken);

    /** 반 공지 SSE 라우팅용 — 이 classNumber에 해당하는 ACTIVE 워크스페이스 전부. */
    List<Workspace> findAllByClassNumberAndStatus(Integer classNumber, WorkspaceStatus status);

    /** 전체공지(classNumber=null) SSE 라우팅용 — ACTIVE 워크스페이스 전부. */
    List<Workspace> findAllByStatus(WorkspaceStatus status);
}
