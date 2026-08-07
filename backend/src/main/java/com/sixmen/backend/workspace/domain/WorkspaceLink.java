package com.sixmen.backend.workspace.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 워크스페이스가 저장해 대시보드 상단에 표시하는 외부 링크 1건.
 *
 * <p>팀 공용 config다 — 워크스페이스 멤버 전원이 추가/수정/삭제한다. {@code workspaceId}는 물리 FK
 * 없이 plain 컬럼으로 보관한다(프로젝트 관례). 표시 순서는 {@code sortOrder}로 고정한다.
 */
@Entity
@Table(name = "workspace_links",
        indexes = @Index(name = "idx_workspace_link_workspace", columnList = "workspace_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkspaceLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(nullable = false, length = 100)
    private String label;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static WorkspaceLink create(Long workspaceId, String label, String url, int sortOrder) {
        WorkspaceLink link = new WorkspaceLink();
        link.workspaceId = workspaceId;
        link.label = label;
        link.url = url;
        link.sortOrder = sortOrder;
        link.createdAt = Instant.now();
        return link;
    }

    public void edit(String label, String url) {
        this.label = label;
        this.url = url;
    }

    public void changeOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }
}
