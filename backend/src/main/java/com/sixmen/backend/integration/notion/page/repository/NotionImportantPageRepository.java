package com.sixmen.backend.integration.notion.page.repository;

import com.sixmen.backend.integration.notion.page.domain.NotionImportantPage;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Workspace 공용 중요문서를 조회·저장하는 Repository. */
public interface NotionImportantPageRepository extends JpaRepository<NotionImportantPage, Long> {

    List<NotionImportantPage> findAllByWorkspaceIdAndPageIdIn(Long workspaceId, Collection<String> pageIds);

    Optional<NotionImportantPage> findByWorkspaceIdAndPageId(Long workspaceId, String pageId);

    List<NotionImportantPage> findAllByWorkspaceId(Long workspaceId);

    void deleteByWorkspaceIdAndPageId(Long workspaceId, String pageId);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            insert into notion_important_pages
                (workspace_id, page_id, title, url, icon, last_edited_time)
            values (:workspaceId, :pageId, :title, :url, :icon, :lastEditedTime)
            on conflict (workspace_id, page_id) do update set
                title = excluded.title,
                url = excluded.url,
                icon = excluded.icon,
                last_edited_time = excluded.last_edited_time
            """, nativeQuery = true)
    void upsertSnapshot(
            @Param("workspaceId") Long workspaceId,
            @Param("pageId") String pageId,
            @Param("title") String title,
            @Param("url") String url,
            @Param("icon") String icon,
            @Param("lastEditedTime") String lastEditedTime);

    @Modifying(flushAutomatically = true)
    @Query("delete from NotionImportantPage page where page.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);
}
