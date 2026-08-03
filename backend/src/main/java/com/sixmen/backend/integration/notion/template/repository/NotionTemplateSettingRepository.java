package com.sixmen.backend.integration.notion.template.repository;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotionTemplateSettingRepository extends JpaRepository<NotionTemplateSetting, Long> {

    List<NotionTemplateSetting> findAllByWorkspaceId(Long workspaceId);

    Optional<NotionTemplateSetting> findByWorkspaceIdAndPurpose(Long workspaceId, NotionDatabasePurpose purpose);

    /** provider Workspace 전환 시 Entity를 적재하지 않고 해당 Workspace 템플릿을 일괄 제거한다. */
    @Modifying(flushAutomatically = true)
    @Query("delete from NotionTemplateSetting setting where setting.workspaceId = :workspaceId")
    int deleteAllByWorkspaceIdInBulk(@Param("workspaceId") Long workspaceId);
}
