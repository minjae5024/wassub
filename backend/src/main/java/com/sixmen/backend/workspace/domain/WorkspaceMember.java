package com.sixmen.backend.workspace.domain;

import com.sixmen.backend.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "workspace_members", uniqueConstraints = {
        @UniqueConstraint(name = "uk_workspace_member_workspace_user", columnNames = {"workspace_id", "user_id"})
}, indexes = {
        // Why: findAllByUserId 는 로그인/워크스페이스 목록 조회마다 실행된다. 유니크 제약은
        // (workspace_id, user_id) 순서라 user_id 단독 조회에 쓰이지 못해 별도 인덱스가 필요하다.
        @Index(name = "idx_workspace_member_user", columnList = "user_id")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkspaceMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkspaceRole role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    public static WorkspaceMember owner(Workspace workspace, User user) {
        return create(workspace, user, WorkspaceRole.OWNER);
    }

    public static WorkspaceMember member(Workspace workspace, User user) {
        return create(workspace, user, WorkspaceRole.MEMBER);
    }

    private static WorkspaceMember create(Workspace workspace, User user, WorkspaceRole role) {
        WorkspaceMember member = new WorkspaceMember();
        member.workspaceId = workspace.getId();
        member.userId = user.getId();
        member.role = role;
        member.joinedAt = Instant.now();
        return member;
    }
}
