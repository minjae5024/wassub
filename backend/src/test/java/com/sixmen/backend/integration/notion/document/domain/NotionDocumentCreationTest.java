package com.sixmen.backend.integration.notion.document.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class NotionDocumentCreationTest {

    private static final Instant NOW = Instant.parse("2026-08-02T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Duration LEASE = Duration.ofMinutes(10);

    @Test
    void startsInProcessingWithRequestSnapshot() {
        NotionDocumentCreation creation = creation();

        assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.PROCESSING);
        assertThat(creation.getDatabaseMappingId()).isEqualTo(3L);
        assertThat(creation.getTemplateSettingId()).isEqualTo(4L);
        assertThat(creation.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void processingCompletesWithPageIdentifierAndUrl() {
        NotionDocumentCreation creation = creation();

        creation.complete("page-1", "https://www.notion.so/page-1", CLOCK);

        assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.COMPLETED);
        assertThat(creation.getNotionPageId()).isEqualTo("page-1");
        assertThat(creation.getUrl()).isEqualTo("https://www.notion.so/page-1");
    }

    @Test
    void completedCreationCannotTransitionAgain() {
        NotionDocumentCreation creation = creation();
        creation.complete("page-1", "https://www.notion.so/page-1", CLOCK);

        assertThatThrownBy(() -> creation.fail(NotionDocumentFailureCode.BAD_REQUEST, CLOCK))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void processingRecordsConfirmedFailure() {
        NotionDocumentCreation creation = creation();

        creation.fail(NotionDocumentFailureCode.RATE_LIMITED, CLOCK);

        assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.FAILED);
        assertThat(creation.getFailureCode()).isEqualTo(NotionDocumentFailureCode.RATE_LIMITED);
    }

    @Test
    void processingRequiresReconciliationForUncertainResult() {
        NotionDocumentCreation creation = creation();

        creation.requireReconciliation(NotionDocumentFailureCode.NETWORK_ERROR, CLOCK);

        assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.RECONCILIATION_REQUIRED);
        assertThat(creation.getFailureCode()).isEqualTo(NotionDocumentFailureCode.NETWORK_ERROR);
    }

    @Test
    void failedCreationRetriesUsingCurrentInputSnapshot() {
        NotionDocumentCreation creation = creation();
        creation.fail(NotionDocumentFailureCode.RATE_LIMITED, CLOCK);

        creation.retry(30L, 40L, "Retry title", CLOCK);

        assertThat(creation.getStatus()).isEqualTo(NotionDocumentCreationStatus.PROCESSING);
        assertThat(creation.getDatabaseMappingId()).isEqualTo(30L);
        assertThat(creation.getTemplateSettingId()).isEqualTo(40L);
        assertThat(creation.getTitle()).isEqualTo("Retry title");
        assertThat(creation.getFailureCode()).isNull();
        assertThat(creation.getNotionPageId()).isNull();
        assertThat(creation.getUrl()).isNull();
    }

    @Test
    void processingLeaseIsExpiredOnlyAfterTenMinutes() {
        NotionDocumentCreation creation = creation();

        Clock exactBoundary = Clock.fixed(NOW.plus(LEASE), ZoneOffset.UTC);
        Clock insideLease = Clock.fixed(NOW.plus(LEASE).minusNanos(1), ZoneOffset.UTC);
        Clock afterBoundary = Clock.fixed(NOW.plus(LEASE).plusNanos(1), ZoneOffset.UTC);

        assertThat(creation.isProcessingLeaseActive(insideLease, LEASE)).isTrue();
        assertThat(creation.isProcessingLeaseActive(exactBoundary, LEASE)).isTrue();
        assertThat(creation.isProcessingLeaseActive(afterBoundary, LEASE)).isFalse();
    }

    private NotionDocumentCreation creation() {
        return NotionDocumentCreation.start(
                1L, 2L, NotionDatabasePurpose.MEETING, 3L, 4L, "request-1", "Weekly meeting", CLOCK);
    }
}
