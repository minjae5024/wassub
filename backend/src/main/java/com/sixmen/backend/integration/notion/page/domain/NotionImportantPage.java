package com.sixmen.backend.integration.notion.page.domain;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Workspace가 공유하는 중요문서와 검증된 provider snapshot. */
@Entity
@Table(name = "notion_important_pages", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_important_page_workspace_page",
        columnNames = {"workspace_id", "page_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionImportantPage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "workspace_id", nullable = false)
    private Long workspaceId;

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

    private NotionImportantPage(Long workspaceId, NotionPageSummary page) {
        this.workspaceId = requirePositiveId(workspaceId, "workspaceId");
        replaceSnapshot(page);
    }

    public static NotionImportantPage create(Long workspaceId, NotionPageSummary page) {
        return new NotionImportantPage(workspaceId, page);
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
