package com.sixmen.backend.integration.jira.repository;

import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JiraWorkspaceConnectionRepository extends JpaRepository<JiraWorkspaceConnection, Long> {

    Optional<JiraWorkspaceConnection> findByWorkspaceId(Long workspaceId);

    /** Jira 웹훅 수신 시 발신자 검증에 쓴다(토큰 → workspace 연결). */
    Optional<JiraWorkspaceConnection> findByWebhookToken(String webhookToken);

    boolean existsByWebhookToken(String webhookToken);

    /** 워크스페이스 삭제 시 암호화 토큰·웹훅 토큰을 담은 연결 행을 제거한다(연결당 1행). */
    void deleteByWorkspaceId(Long workspaceId);

    /**
     * 갱신을 위한 행 잠금 조회. 팀 공유 토큰이라 동시 갱신 가능성이 높은데, 회전식 refresh token은
     * 중복 갱신 시 이미 회전된 값으로 재시도해 <b>연동이 조용히 끊긴다</b>. 반드시 잠그고 갱신한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from JiraWorkspaceConnection c where c.workspaceId = :workspaceId")
    Optional<JiraWorkspaceConnection> findByWorkspaceIdForUpdate(@Param("workspaceId") Long workspaceId);
}
