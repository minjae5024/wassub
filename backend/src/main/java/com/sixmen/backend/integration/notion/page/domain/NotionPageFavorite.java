package com.sixmen.backend.integration.notion.page.domain;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 인증 사용자 개인의 즐겨찾기와 검증된 provider snapshot. */
@Entity
@Table(name = "notion_page_favorites", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_page_favorite_workspace_user_page",
        columnNames = {"workspace_id", "user_id", "page_id"}), indexes = @Index(
                name = "idx_notion_page_favorite_workspace_user",
                columnList = "workspace_id,user_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionPageFavorite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "page_id", nullable = false, length = 255)
    private String pageId;

    @Column(nullable = false, length = 2000)
    private String title;

    @Column(nullable = false, length = 2048)
    private String url;

    @Column(length = 2048)
    private String icon;

    @Column(name = "last_edited_time", nullable = false, length = 64)
    private String lastEditedTime;

    private NotionPageFavorite(Long workspaceId, Long userId, NotionPageSummary page) {
        this.workspaceId = requirePositiveId(workspaceId, "workspaceId");
        this.userId = requirePositiveId(userId, "userId");
        replaceSnapshot(page);
    }

    public static NotionPageFavorite create(Long workspaceId, Long userId, NotionPageSummary page) {
        return new NotionPageFavorite(workspaceId, userId, page);
    }

    public void refreshSnapshot(NotionPageSummary page) {
        replaceSnapshot(page);
    }

    private void replaceSnapshot(NotionPageSummary page) {
        Objects.requireNonNull(page, "page");
        String canonicalPageId = requireNonBlank(page.id(), "pageId");
        if (pageId != null && !pageId.equals(canonicalPageId)) {
            throw new IllegalArgumentException("기존 pageId와 다른 Notion 페이지 snapshot으로 변경할 수 없습니다.");
        }
        this.pageId = canonicalPageId;
        this.title = Objects.requireNonNull(page.title(), "page.title");
        this.url = requireNonBlank(page.url(), "page.url");
        this.icon = page.icon();
        this.lastEditedTime = requireNonBlank(page.lastEditedTime(), "page.lastEditedTime");
    }

    private static Long requirePositiveId(Long value, String fieldName) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException(fieldName + "는 양수여야 합니다.");
        }
        return value;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
