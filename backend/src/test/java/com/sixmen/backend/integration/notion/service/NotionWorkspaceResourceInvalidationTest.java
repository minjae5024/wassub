package com.sixmen.backend.integration.notion.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sixmen.backend.integration.notion.client.NotionOwnerInfo;
import com.sixmen.backend.integration.notion.client.NotionPageSummary;
import com.sixmen.backend.integration.notion.client.NotionTokenExchangeResult;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.domain.NotionConnection;
import com.sixmen.backend.integration.notion.page.domain.NotionImportantPage;
import com.sixmen.backend.integration.notion.page.domain.NotionPageFavorite;
import com.sixmen.backend.integration.notion.page.repository.NotionImportantPageRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.integration.notion.repository.NotionConnectionRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.security.NotionTokenPurpose;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;

/** 연결 전환과 최종 해제가 실제 저장소의 모든 provider 종속 상태를 함께 비우는지 검증한다. */
@DataJpaTest
class NotionWorkspaceResourceInvalidationTest {

    private static final Long WORKSPACE_ID = 701L;
    private static final Instant NOW = Instant.parse("2026-07-31T07:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Autowired private NotionConnectionRepository connectionRepository;
    @Autowired private NotionTemplateSettingRepository templateRepository;
    @Autowired private NotionDatabaseMappingRepository databaseRepository;
    @Autowired private NotionPageFavoriteRepository favoriteRepository;
    @Autowired private NotionImportantPageRepository importantRepository;

    private NotionWorkspaceResourceResetService resetService;

    @BeforeEach
    void setUp() {
        resetService = new NotionWorkspaceResourceResetService(
                templateRepository, databaseRepository, favoriteRepository, importantRepository);
    }

    /** provider Workspace가 바뀐 재연결은 연결 행을 유지하되 이전 resource 세 종류를 모두 제거한다. */
    @Test
    void reconnectingDifferentProviderWorkspaceClearsAllDependentResources() {
        seedConnectionAndResources(false);
        NotionConnectionService service = new NotionConnectionService(
                connectionRepository, passthroughCipher(), resetService, CLOCK);

        NotionConnection saved = service.saveOrUpdate(WORKSPACE_ID, tokenResult("provider-workspace-new"));

        assertThat(saved.getWorkspaceId()).isEqualTo("provider-workspace-new");
        assertResourcesCleared();
    }

    /** revoke 완료 행의 최종 삭제는 연결과 provider resource 상태를 같은 트랜잭션에서 제거한다. */
    @Test
    void deletingRevokedConnectionClearsAllDependentResources() {
        seedConnectionAndResources(true);
        NotionConnectionDisconnectTransactionService service = new NotionConnectionDisconnectTransactionService(
                connectionRepository, resetService, CLOCK);

        service.deleteRevokedConnection(WORKSPACE_ID);
        connectionRepository.flush();

        assertThat(connectionRepository.findByServiceWorkspaceId(WORKSPACE_ID)).isEmpty();
        assertResourcesCleared();
    }

    private void seedConnectionAndResources(boolean revoked) {
        NotionConnection connection = NotionConnection.create(
                WORKSPACE_ID, "provider-workspace-old", "기존", null, "bot", "owner", "bearer",
                "access-old", null, null, NOW.minusSeconds(60));
        if (revoked) {
            connection.beginDisconnect(NOW.minusSeconds(30));
            connection.markRevoked(NOW.minusSeconds(10));
        }
        connectionRepository.saveAndFlush(connection);

        NotionDatabaseMapping mapping = NotionDatabaseMapping.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, "parent-page", CLOCK);
        mapping.claim(CLOCK);
        mapping.recordDatabaseId("database-old", CLOCK);
        mapping.activate("data-source-old", "https://notion.so/database-old", CLOCK);
        databaseRepository.saveAndFlush(mapping);
        templateRepository.saveAndFlush(NotionTemplateSetting.create(
                WORKSPACE_ID, NotionDatabasePurpose.MEETING, mapping.getId(), "회의", "# 회의"));
        NotionPageSummary page = new NotionPageSummary(
                "parent-page", "프로젝트", "https://notion.so/parent-page", null, "2026-07-31");
        favoriteRepository.saveAndFlush(NotionPageFavorite.create(WORKSPACE_ID, 88L, page));
        importantRepository.saveAndFlush(NotionImportantPage.create(WORKSPACE_ID, page));
    }

    private void assertResourcesCleared() {
        assertThat(templateRepository.findAllByWorkspaceId(WORKSPACE_ID)).isEmpty();
        assertThat(databaseRepository.findAllByWorkspaceIdOrderByPurpose(WORKSPACE_ID)).isEmpty();
        assertThat(favoriteRepository.findAllByWorkspaceIdAndUserId(WORKSPACE_ID, 88L)).isEmpty();
        assertThat(importantRepository.findAllByWorkspaceId(WORKSPACE_ID)).isEmpty();
    }

    private NotionTokenExchangeResult tokenResult(String providerWorkspaceId) {
        return new NotionTokenExchangeResult(
                "access-new", "bearer", null, "bot-new", providerWorkspaceId, "새 Workspace", null,
                new NotionOwnerInfo("user", "owner-new"), null);
    }

    private NotionTokenCipher passthroughCipher() {
        return new NotionTokenCipher() {
            @Override
            public String encrypt(String plaintext, NotionTokenPurpose purpose) {
                return "encrypted-" + plaintext;
            }

            @Override
            public String decrypt(String ciphertext, NotionTokenPurpose purpose) {
                return ciphertext;
            }
        };
    }
}
