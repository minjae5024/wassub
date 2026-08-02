package com.sixmen.backend.integration.notion.page.repository;

import com.sixmen.backend.integration.notion.page.domain.NotionPagePreference;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Workspace별 페이지 분류 상태를 조회·저장하는 Repository. */
public interface NotionPagePreferenceRepository extends JpaRepository<NotionPagePreference, Long> {

    List<NotionPagePreference> findAllByWorkspaceIdAndPageIdIn(Long workspaceId, Collection<String> pageIds);

    Optional<NotionPagePreference> findByWorkspaceIdAndPageId(Long workspaceId, String pageId);

    List<NotionPagePreference> findAllByWorkspaceId(Long workspaceId);
}
