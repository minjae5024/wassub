package com.sixmen.backend.integration.notion.document.service;

import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.DECISION;
import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.MEETING;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.COMPLETED;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.FAILED;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.PROCESSING;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode.BAD_REQUEST;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode.NETWORK_ERROR;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.IN_PROGRESS;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.NEW;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.RECONCILIATION_REQUIRED;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.REPLAYED;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.REQUEST_CONFLICT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotionDocumentCreationStateWriterTest {

    private static final Instant NOW = Instant.parse("2026-08-02T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock private NotionDocumentCreationRepository repository;
    private NotionDocumentCreationStateWriter writer;

    @BeforeEach
    void setUp() {
        writer = new NotionDocumentCreationStateWriter(repository, CLOCK);
    }

    @Test
    void newRequestStartsProcessingAndReturnsNew() {
        NotionDocumentClaimRequest request = request(MEETING);
        when(repository.saveAndFlush(any(NotionDocumentCreation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        NotionDocumentCreationClaim claim = writer.createNew(request);

        assertThat(claim.disposition()).isEqualTo(NEW);
        assertThat(claim.creation().getStatus()).isEqualTo(PROCESSING);
        assertThat(claim.creation().getIdempotencyKey()).isEqualTo("request-1");
    }

    @Test
    void completedRequestIsReplayed() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        creation.complete("page-1", "https://notion.so/page-1", CLOCK);
        stubLockedExisting(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(MEETING));

        assertThat(claim.disposition()).isEqualTo(REPLAYED);
        assertThat(claim.creation().getStatus()).isEqualTo(COMPLETED);
    }

    @Test
    void sameKeyWithDifferentPurposeIsRequestConflictWithoutMutation() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        stubLockedExisting(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(DECISION));

        assertThat(claim.disposition()).isEqualTo(REQUEST_CONFLICT);
        assertThat(claim.creation().getStatus()).isEqualTo(PROCESSING);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void processingWithinTenMinuteLeaseRemainsInProgress() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        writer = new NotionDocumentCreationStateWriter(
                repository, Clock.fixed(NOW.plusSeconds(600), ZoneOffset.UTC));
        stubLockedExisting(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(MEETING));

        assertThat(claim.disposition()).isEqualTo(IN_PROGRESS);
        assertThat(claim.creation().getStatus()).isEqualTo(PROCESSING);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void expiredProcessingLeasePersistsReconciliationRequired() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        writer = new NotionDocumentCreationStateWriter(
                repository, Clock.fixed(NOW.plusSeconds(601), ZoneOffset.UTC));
        stubLockedExisting(creation);
        when(repository.saveAndFlush(creation)).thenReturn(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(MEETING));

        assertThat(claim.disposition()).isEqualTo(RECONCILIATION_REQUIRED);
        assertThat(claim.creation().getStatus()).isEqualTo(
                com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus
                        .RECONCILIATION_REQUIRED);
        assertThat(claim.creation().getFailureCode()).isEqualTo(UNKNOWN_PROVIDER_ERROR);
        verify(repository).saveAndFlush(creation);
    }

    @Test
    void existingReconciliationRequestStillRequiresReconciliation() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        creation.requireReconciliation(NETWORK_ERROR, CLOCK);
        stubLockedExisting(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(MEETING));

        assertThat(claim.disposition()).isEqualTo(RECONCILIATION_REQUIRED);
        assertThat(claim.creation().getFailureCode()).isEqualTo(NETWORK_ERROR);
    }

    @Test
    void failedRequestRetriesWithCurrentSnapshotAndReturnsNew() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        creation.fail(BAD_REQUEST, CLOCK);
        stubLockedExisting(creation);
        when(repository.saveAndFlush(creation)).thenReturn(creation);

        NotionDocumentCreationClaim claim = writer.claimExisting(request(MEETING));

        assertThat(claim.disposition()).isEqualTo(NEW);
        assertThat(claim.creation().getStatus()).isEqualTo(PROCESSING);
        assertThat(claim.creation().getDatabaseMappingId()).isEqualTo(30L);
        assertThat(claim.creation().getTemplateSettingId()).isEqualTo(40L);
        assertThat(claim.creation().getTitle()).isEqualTo("회의록 - 2026-08-02");
        assertThat(claim.creation().getFailureCode()).isNull();
        verify(repository).saveAndFlush(creation);
    }

    @Test
    void completeLocksByIdBeforePersistingTransition() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        setId(creation, 91L);
        when(repository.findByIdForUpdate(91L)).thenReturn(Optional.of(creation));
        when(repository.saveAndFlush(creation)).thenReturn(creation);

        NotionDocumentCreation result =
                writer.complete(91L, "page-1", "https://notion.so/page-1");

        assertThat(result.getStatus()).isEqualTo(COMPLETED);
        verify(repository).findByIdForUpdate(91L);
        verify(repository).saveAndFlush(creation);
    }

    @Test
    void failLocksByIdBeforePersistingTransition() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        setId(creation, 92L);
        when(repository.findByIdForUpdate(92L)).thenReturn(Optional.of(creation));

        writer.fail(92L, BAD_REQUEST);

        assertThat(creation.getStatus()).isEqualTo(FAILED);
        verify(repository).findByIdForUpdate(92L);
        verify(repository).saveAndFlush(creation);
    }

    @Test
    void requireReconciliationLocksByIdBeforePersistingTransition() {
        NotionDocumentCreation creation = processing(MEETING, CLOCK);
        setId(creation, 93L);
        when(repository.findByIdForUpdate(93L)).thenReturn(Optional.of(creation));

        writer.requireReconciliation(93L, NETWORK_ERROR);

        assertThat(creation.getStatus()).isEqualTo(
                com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus
                        .RECONCILIATION_REQUIRED);
        verify(repository).findByIdForUpdate(93L);
        verify(repository).saveAndFlush(creation);
    }

    private void stubLockedExisting(NotionDocumentCreation creation) {
        when(repository.findByWorkspaceIdAndIdempotencyKeyForUpdate(10L, "request-1"))
                .thenReturn(Optional.of(creation));
    }

    private NotionDocumentClaimRequest request(NotionDatabasePurpose purpose) {
        return new NotionDocumentClaimRequest(
                10L, 20L, purpose, 30L, 40L, "request-1", "회의록 - 2026-08-02");
    }

    private NotionDocumentCreation processing(NotionDatabasePurpose purpose, Clock clock) {
        return NotionDocumentCreation.start(
                10L, 20L, purpose, 3L, 4L, "request-1", "old title", clock);
    }

    private void setId(NotionDocumentCreation creation, Long id) {
        ReflectionTestUtils.setField(creation, "id", id);
    }
}
