package com.sixmen.backend.integration.notion.page.repository;

import com.sixmen.backend.integration.notion.page.domain.NotionPagePreference;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Workspace별 페이지 분류 상태를 조회·저장하는 Repository. */
public interface NotionPagePreferenceRepository extends JpaRepository<NotionPagePreference, Long> {

    List<NotionPagePreference> findAllByWorkspaceIdAndPageIdIn(Long workspaceId, Collection<String> pageIds);

    Optional<NotionPagePreference> findByWorkspaceIdAndPageId(Long workspaceId, String pageId);

    List<NotionPagePreference> findAllByWorkspaceId(Long workspaceId);

    /** provider Workspace 전환 시 검증된 페이지 snapshot을 Entity 적재 없이 일괄 제거한다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from NotionPagePreference preference where preference.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);
}
