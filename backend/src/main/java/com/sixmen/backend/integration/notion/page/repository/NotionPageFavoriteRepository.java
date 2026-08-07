package com.sixmen.backend.integration.notion.page.repository;

import com.sixmen.backend.integration.notion.page.domain.NotionPageFavorite;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 사용자 개인 즐겨찾기를 조회·저장하는 Repository. */
public interface NotionPageFavoriteRepository extends JpaRepository<NotionPageFavorite, Long> {

    List<NotionPageFavorite> findAllByWorkspaceIdAndUserIdAndPageIdIn(
            Long workspaceId, Long userId, Collection<String> pageIds);

    Optional<NotionPageFavorite> findByWorkspaceIdAndUserIdAndPageId(
            Long workspaceId, Long userId, String pageId);

    List<NotionPageFavorite> findAllByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    void deleteByWorkspaceIdAndUserIdAndPageId(Long workspaceId, Long userId, String pageId);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            insert into notion_page_favorites
                (workspace_id, user_id, page_id, title, url, icon, last_edited_time)
            values (:workspaceId, :userId, :pageId, :title, :url, :icon, :lastEditedTime)
            on conflict (workspace_id, user_id, page_id) do update set
                title = excluded.title,
                url = excluded.url,
                icon = excluded.icon,
                last_edited_time = excluded.last_edited_time
            """, nativeQuery = true)
    void upsertSnapshot(
            @Param("workspaceId") Long workspaceId,
            @Param("userId") Long userId,
            @Param("pageId") String pageId,
            @Param("title") String title,
            @Param("url") String url,
            @Param("icon") String icon,
            @Param("lastEditedTime") String lastEditedTime);

    @Modifying(flushAutomatically = true)
    @Query("delete from NotionPageFavorite favorite where favorite.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);

    @Modifying(flushAutomatically = true)
    @Query("delete from NotionPageFavorite favorite where favorite.userId = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
