package com.sixmen.backend.integration.notion.document.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
class NotionDocumentCreationRepositoryTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-08-02T00:00:00Z"), ZoneOffset.UTC);

    @Autowired private NotionDocumentCreationRepository repository;
    @Autowired private EntityManager entityManager;

    @Test
    void workspaceAndIdempotencyKeyAreUniqueWhileKeysCanRepeatAcrossWorkspaces() {
        repository.saveAndFlush(creation(10L, "request-1"));

        assertThatThrownBy(() -> repository.saveAndFlush(creation(10L, "request-1")))
                .isInstanceOf(DataIntegrityViolationException.class);

        entityManager.clear();
        repository.saveAndFlush(creation(20L, "request-1"));
        assertThat(repository.findByWorkspaceIdAndIdempotencyKey(20L, "request-1")).isPresent();
    }

    @Test
    void lockedLookupsReturnTheSavedCreation() {
        NotionDocumentCreation saved = repository.saveAndFlush(creation(10L, "request-1"));
        entityManager.clear();

        assertThat(repository.findByWorkspaceIdAndIdempotencyKeyForUpdate(10L, "request-1"))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(saved.getId()));
        assertThat(repository.findByIdForUpdate(saved.getId()))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(saved.getId()));
    }

    private NotionDocumentCreation creation(Long workspaceId, String idempotencyKey) {
        return NotionDocumentCreation.start(
                workspaceId, 2L, NotionDatabasePurpose.MEETING, 3L, 4L, idempotencyKey, "Weekly meeting", CLOCK);
    }
}
