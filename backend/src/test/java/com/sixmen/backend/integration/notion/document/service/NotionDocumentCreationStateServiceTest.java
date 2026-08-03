package com.sixmen.backend.integration.notion.document.service;

import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.MEETING;
import static com.sixmen.backend.integration.notion.document.service.NotionDocumentClaimDisposition.REPLAYED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.repository.NotionDocumentCreationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class NotionDocumentCreationStateServiceTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-08-02T00:00:00Z"), ZoneOffset.UTC);

    @Mock private NotionDocumentCreationRepository repository;
    @Mock private NotionDocumentCreationStateWriter writer;
    @InjectMocks private NotionDocumentCreationStateService service;

    @Test
    void uniqueCollisionIsRecoveredByClaimingTheWinnerAfterCreateTransactionEnds() {
        NotionDocumentCreation existing = creation("request-1");
        when(repository.findByWorkspaceIdAndIdempotencyKey(10L, "request-1"))
                .thenReturn(Optional.empty());
        NotionDocumentClaimRequest request = request("request-1");
        when(writer.createNew(request))
                .thenThrow(new DataIntegrityViolationException("duplicate"));
        when(writer.claimExisting(request))
                .thenReturn(new NotionDocumentCreationClaim(existing, REPLAYED));

        NotionDocumentCreationClaim result = service.claim(
                10L, 20L, MEETING, 30L, 40L,
                "request-1", "회의록 - 2026-08-02");

        assertThat(result.disposition()).isEqualTo(REPLAYED);
        assertThat(result.creation()).isSameAs(existing);
        verify(writer).claimExisting(request);
    }

    @Test
    void existingKeyUsesLockedExistingClaimWithoutAttemptingInsert() {
        NotionDocumentCreation existing = creation("request-1");
        NotionDocumentClaimRequest request = request("request-1");
        when(repository.findByWorkspaceIdAndIdempotencyKey(10L, "request-1"))
                .thenReturn(Optional.of(existing));
        when(writer.claimExisting(request))
                .thenReturn(new NotionDocumentCreationClaim(existing, REPLAYED));

        assertThat(service.claim(
                10L, 20L, MEETING, 30L, 40L,
                " request-1 ", "회의록 - 2026-08-02").disposition())
                .isEqualTo(REPLAYED);

        verify(writer, never()).createNew(request);
    }

    @Test
    void idempotencyKeyIsNormalizedBeforeRepositoryLookup() {
        when(repository.findByWorkspaceIdAndIdempotencyKey(10L, "request-1"))
                .thenReturn(Optional.empty());
        NotionDocumentClaimRequest normalized = request("request-1");
        when(writer.createNew(normalized))
                .thenReturn(new NotionDocumentCreationClaim(creation("request-1"), REPLAYED));

        service.claim(10L, 20L, MEETING, 30L, 40L,
                " request-1 ", "회의록 - 2026-08-02");

        verify(writer).createNew(normalized);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidClaims")
    void invalidClaimIsRejectedBeforeRepositoryOrWriter(
            String caseName,
            Long workspaceId,
            Long userId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            Long templateSettingId,
            String idempotencyKey,
            String title,
            Class<? extends Throwable> exceptionType,
            String message
    ) {
        assertThatThrownBy(() -> service.claim(
                workspaceId, userId, purpose, databaseMappingId, templateSettingId,
                idempotencyKey, title))
                .isInstanceOf(exceptionType)
                .hasMessage(message);

        verifyNoInteractions(repository, writer);
    }

    private static Stream<Arguments> invalidClaims() {
        return Stream.of(
                invalid("null workspace", null, 20L, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "workspaceId는 양수여야 합니다."),
                invalid("zero workspace", 0L, 20L, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "workspaceId는 양수여야 합니다."),
                invalid("negative workspace", -1L, 20L, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "workspaceId는 양수여야 합니다."),
                invalid("null user", 10L, null, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "userId는 양수여야 합니다."),
                invalid("zero user", 10L, 0L, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "userId는 양수여야 합니다."),
                invalid("negative user", 10L, -1L, MEETING, 30L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "userId는 양수여야 합니다."),
                invalid("null purpose", 10L, 20L, null, 30L, 40L,
                        "request-1", "title", NullPointerException.class,
                        "purpose는 필수입니다."),
                invalid("null mapping", 10L, 20L, MEETING, null, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "databaseMappingId는 양수여야 합니다."),
                invalid("zero mapping", 10L, 20L, MEETING, 0L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "databaseMappingId는 양수여야 합니다."),
                invalid("negative mapping", 10L, 20L, MEETING, -1L, 40L,
                        "request-1", "title", IllegalArgumentException.class,
                        "databaseMappingId는 양수여야 합니다."),
                invalid("null template", 10L, 20L, MEETING, 30L, null,
                        "request-1", "title", IllegalArgumentException.class,
                        "templateSettingId는 양수여야 합니다."),
                invalid("zero template", 10L, 20L, MEETING, 30L, 0L,
                        "request-1", "title", IllegalArgumentException.class,
                        "templateSettingId는 양수여야 합니다."),
                invalid("negative template", 10L, 20L, MEETING, 30L, -1L,
                        "request-1", "title", IllegalArgumentException.class,
                        "templateSettingId는 양수여야 합니다."),
                invalid("blank key", 10L, 20L, MEETING, 30L, 40L,
                        " ", "title", IllegalArgumentException.class,
                        "Idempotency-Key는 비어 있을 수 없습니다."),
                invalid("oversized key", 10L, 20L, MEETING, 30L, 40L,
                        "x".repeat(129), "title", IllegalArgumentException.class,
                        "Idempotency-Key는 128자를 초과할 수 없습니다."),
                invalid("blank title", 10L, 20L, MEETING, 30L, 40L,
                        "request-1", " ", IllegalArgumentException.class,
                        "title는 비어 있을 수 없습니다."),
                invalid("oversized title", 10L, 20L, MEETING, 30L, 40L,
                        "request-1", "x".repeat(256), IllegalArgumentException.class,
                        "title 길이는 255자를 초과할 수 없습니다."));
    }

    private static Arguments invalid(
            String caseName,
            Long workspaceId,
            Long userId,
            NotionDatabasePurpose purpose,
            Long databaseMappingId,
            Long templateSettingId,
            String idempotencyKey,
            String title,
            Class<? extends Throwable> exceptionType,
            String message
    ) {
        return Arguments.of(
                caseName, workspaceId, userId, purpose, databaseMappingId,
                templateSettingId, idempotencyKey, title, exceptionType, message);
    }

    private NotionDocumentClaimRequest request(String key) {
        return new NotionDocumentClaimRequest(
                10L, 20L, MEETING, 30L, 40L, key, "회의록 - 2026-08-02");
    }

    private NotionDocumentCreation creation(String key) {
        return NotionDocumentCreation.start(
                10L, 20L, MEETING, 30L, 40L, key, "회의록 - 2026-08-02", CLOCK);
    }
}
