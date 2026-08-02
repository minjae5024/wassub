package com.sixmen.backend.integration.notion.page.domain;

import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.util.Objects;

/**
 * Workspace가 공유하는 Notion 페이지 분류 상태와 검증된 provider snapshot.
 *
 * <p>OWNER가 상태를 변경할 때 Notion에서 다시 조회한 canonical 페이지 ID와 표시 정보를 함께 저장한다.
 * 등록 목록은 이 snapshot을 사용하므로 페이지별 provider 재조회 없이 동일한 팀 공용 목록을 반환한다.
 */
@Entity
@Table(name = "notion_page_preferences", uniqueConstraints = @UniqueConstraint(
        name = "uk_notion_page_preference_workspace_page", columnNames = {"workspace_id", "page_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotionPagePreference {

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

    @Column(nullable = false)
    private boolean favorite;

    @Column(nullable = false)
    private boolean important;

    private NotionPagePreference(
            Long workspaceId, NotionPageSummary page, boolean favorite, boolean important) {
        this.workspaceId = requirePositiveId(workspaceId);
        replaceSnapshot(page);
        this.favorite = favorite;
        this.important = important;
    }

    /** Notion이 확인한 canonical 페이지 snapshot과 팀의 최초 분류 상태를 함께 만든다. */
    public static NotionPagePreference create(
            Long workspaceId, NotionPageSummary page, boolean favorite, boolean important) {
        return new NotionPagePreference(workspaceId, page, favorite, important);
    }

    /** OWNER가 요청한 최신 공용 분류와 같은 canonical 페이지의 최신 snapshot으로 교체한다. */
    public void changePreference(NotionPageSummary page, boolean favorite, boolean important) {
        replaceSnapshot(page);
        this.favorite = favorite;
        this.important = important;
    }

    /** 어떤 분류도 남지 않아 저장 행을 제거할 수 있는지 판단한다. */
    public boolean isUncategorized() {
        return !favorite && !important;
    }

    private static Long requirePositiveId(Long value) {
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("workspaceId는 양수여야 합니다.");
        }
        return value;
    }

    private static String requirePageId(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("pageId는 비어 있을 수 없습니다.");
        }
        return value;
    }

    /** provider가 검증한 페이지 정보만 저장하고 기존 행의 canonical ID가 바뀌는 것은 차단한다. */
    private void replaceSnapshot(NotionPageSummary page) {
        Objects.requireNonNull(page, "page");
        String canonicalPageId = requirePageId(page.id());
        if (pageId != null && !pageId.equals(canonicalPageId)) {
            throw new IllegalArgumentException("기존 pageId와 다른 Notion 페이지 snapshot으로 변경할 수 없습니다.");
        }
        this.pageId = canonicalPageId;
        this.title = Objects.requireNonNull(page.title(), "page.title");
        this.url = requireNonBlank(page.url(), "page.url");
        this.icon = page.icon();
        this.lastEditedTime = requireNonBlank(page.lastEditedTime(), "page.lastEditedTime");
    }

    /** snapshot의 필수 문자열이 null 또는 공백인 provider 응답을 저장 경계에서 차단한다. */
    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + "은 비어 있을 수 없습니다.");
        }
        return value;
    }
}
