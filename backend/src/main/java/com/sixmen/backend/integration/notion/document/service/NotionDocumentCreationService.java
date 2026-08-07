package com.sixmen.backend.integration.notion.document.service;

import static com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus.ACTIVE;
import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionCreatedPage;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.database.repository.NotionDatabaseMappingRepository;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreation;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentFailureCode;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateRequest;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateResponse;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionUnavailableException;
import com.sixmen.backend.integration.notion.template.domain.NotionTemplateSetting;
import com.sixmen.backend.integration.notion.template.repository.NotionTemplateSettingRepository;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Orchestrates one idempotent Workspace document creation across authorization, active Notion
 * configuration, short durable state transitions and the remote page creation boundary.
 *
 * <p>This coordinator deliberately owns no transaction. Claiming and finalizing are delegated to
 * the state service's independent writer transactions, while the potentially slow provider call
 * runs between them without holding database locks or making a rollback erase an observed outcome.
 */
@Service
public class NotionDocumentCreationService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String CONFIGURATION_MESSAGE = "Notion 문서 생성 설정을 확인해 주세요.";
    private static final String PROVIDER_FAILURE_MESSAGE = "Notion 문서를 생성하지 못했습니다.";
    private static final String AUTHENTICATION_MESSAGE = "Notion 연결을 다시 확인해 주세요.";
    private static final String UNCERTAIN_FAILURE_MESSAGE = "Notion 문서 생성 결과 확인이 필요합니다.";

    private final WorkspaceAuthorizationService authorizationService;
    private final NotionDatabaseMappingRepository mappingRepository;
    private final NotionTemplateSettingRepository templateRepository;
    private final NotionDocumentCreationStateService stateService;
    private final NotionApiService notionApiService;
    private final Clock clock;

    /**
     * Creates an orchestration boundary with explicit repositories, durable state coordinator,
     * provider service and clock so configuration validation and calendar-title behavior are
     * deterministic in tests.
     */
    public NotionDocumentCreationService(
            WorkspaceAuthorizationService authorizationService,
            NotionDatabaseMappingRepository mappingRepository,
            NotionTemplateSettingRepository templateRepository,
            NotionDocumentCreationStateService stateService,
            NotionApiService notionApiService,
            Clock clock
    ) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.mappingRepository = Objects.requireNonNull(mappingRepository, "mappingRepository");
        this.templateRepository = Objects.requireNonNull(templateRepository, "templateRepository");
        this.stateService = Objects.requireNonNull(stateService, "stateService");
        this.notionApiService = Objects.requireNonNull(notionApiService, "notionApiService");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Creates or replays the document identified by the Workspace-scoped idempotency key.
     *
     * <p>Membership and the current mapping/template relationship are validated before a durable
     * claim. Only a {@code NEW} claim may cross the provider boundary; every other disposition
     * either returns stored completion data or raises a deterministic conflict.
     *
     * @return a newly finalized or replayed durable creation result
     * @throws NotionDocumentCreationException when configuration, idempotency or provider handling
     *         cannot produce a completed response
     */
    // ponytail: no transaction may span this method because the remote call must sit between the
    // independently committed claim and outcome writes, preserving evidence across provider latency.
    public NotionDocumentCreateResponse create(
            Long userId,
            Long workspaceId,
            String idempotencyKey,
            NotionDocumentCreateRequest request
    ) {
        authorizationService.requireMember(userId, workspaceId);
        NotionDatabasePurpose purpose = Objects.requireNonNull(request, "request").purpose();
        NotionDatabaseMapping mapping = requireActiveMapping(workspaceId, purpose);
        NotionTemplateSetting template = requireTemplate(workspaceId, purpose, mapping.getId());
        String title = template.getTitle() + " - " + LocalDate.now(clock.withZone(SEOUL));

        NotionDocumentCreationClaim claim = stateService.claim(
                workspaceId,
                userId,
                purpose,
                mapping.getId(),
                template.getId(),
                idempotencyKey,
                title);

        return switch (claim.disposition()) {
            case REPLAYED -> NotionDocumentCreateResponse.replayed(claim.creation());
            case NEW -> createInNotionAndFinalize(claim.creation(), mapping, template);
            case IN_PROGRESS -> throw conflict("동일한 요청을 처리하고 있습니다.");
            case RECONCILIATION_REQUIRED -> throw conflict("문서 생성 결과 확인이 필요합니다.");
            case REQUEST_CONFLICT -> throw conflict("동일한 멱등키의 요청 내용이 다릅니다.");
        };
    }

    private NotionDocumentCreateResponse createInNotionAndFinalize(
            NotionDocumentCreation creation,
            NotionDatabaseMapping mapping,
            NotionTemplateSetting template
    ) {
        NotionCreatedPage page;
        try {
            // ponytail: Markdown is a persisted user artifact, so even invisible leading/trailing
            // whitespace must cross the provider boundary without normalization or reconstruction.
            page = notionApiService.createPage(
                    creation.getWorkspaceId(),
                    mapping.getDataSourceId(),
                    creation.getPurpose().titlePropertyName(),
                    creation.getTitle(),
                    template.getMarkdown());
        } catch (NotionConnectionUnavailableException exception) {
            stateService.fail(creation.getId(), NotionDocumentFailureCode.AUTHENTICATION_REQUIRED);
            // ponytail: the durable failure must commit before control unwinds into HTTP handling,
            // otherwise the client sees a retryable response while the row still says PROCESSING.
            throw safeException(CONFLICT, AUTHENTICATION_MESSAGE);
        } catch (NotionApiException exception) {
            throw handleProviderFailure(creation.getId(), exception);
        } catch (RuntimeException exception) {
            stateService.requireReconciliation(
                    creation.getId(), NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR);
            // ponytail: an unclassified exception cannot prove whether Notion accepted the request,
            // so preserving reconciliation state takes precedence over propagating its raw details.
            throw safeException(SERVICE_UNAVAILABLE, UNCERTAIN_FAILURE_MESSAGE);
        }

        // ponytail: a success is caller-visible only after its page identity is committed, preventing
        // a completed HTTP response whose idempotency row could still trigger another provider call.
        NotionDocumentCreation completed = stateService.complete(
                creation.getId(), page.id(), page.url());
        return NotionDocumentCreateResponse.completed(completed);
    }

    private NotionDocumentCreationException handleProviderFailure(
            Long creationId,
            NotionApiException exception
    ) {
        NotionDocumentFailureCode code = failureCode(exception.failure());
        if (isConfirmedFailure(exception.failure())) {
            stateService.fail(creationId, code);
            HttpStatus status = exception.failure() == NotionApiFailure.RATE_LIMITED
                    ? SERVICE_UNAVAILABLE
                    : BAD_GATEWAY;
            // ponytail: confirmed rejection allows retry, while the fixed message prevents provider
            // response text or exception details from becoming part of the public API contract.
            return safeException(status, PROVIDER_FAILURE_MESSAGE);
        }

        stateService.requireReconciliation(creationId, code);
        // ponytail: transport and malformed-response failures leave remote creation uncertain, so
        // automatic retry is blocked before a safe error response can invite another client action.
        return safeException(SERVICE_UNAVAILABLE, UNCERTAIN_FAILURE_MESSAGE);
    }

    private NotionDatabaseMapping requireActiveMapping(
            Long workspaceId,
            NotionDatabasePurpose purpose
    ) {
        return mappingRepository.findByWorkspaceIdAndPurpose(workspaceId, purpose)
                .filter(mapping -> Objects.equals(mapping.getWorkspaceId(), workspaceId))
                .filter(mapping -> mapping.getPurpose() == purpose)
                .filter(mapping -> mapping.getStatus() == ACTIVE)
                .filter(mapping -> mapping.getDataSourceId() != null
                        && !mapping.getDataSourceId().isBlank())
                .orElseThrow(() -> conflict(CONFIGURATION_MESSAGE));
    }

    private NotionTemplateSetting requireTemplate(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            Long mappingId
    ) {
        return templateRepository.findByWorkspaceIdAndPurpose(workspaceId, purpose)
                .filter(template -> Objects.equals(template.getWorkspaceId(), workspaceId))
                .filter(template -> template.getPurpose() == purpose)
                .filter(template -> Objects.equals(template.getDatabaseMappingId(), mappingId))
                .orElseThrow(() -> conflict(CONFIGURATION_MESSAGE));
    }

    // ponytail: this split encodes whether Notion conclusively rejected the POST or may have created
    // a page despite the observed failure; conflating them can either duplicate pages or block retries.
    private static boolean isConfirmedFailure(NotionApiFailure failure) {
        return switch (failure) {
            case BAD_REQUEST, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, RATE_LIMITED -> true;
            case PROVIDER_UNAVAILABLE, NETWORK_ERROR, INVALID_RESPONSE,
                    CONFLICT, UNKNOWN_PROVIDER_ERROR -> false;
        };
    }

    private static NotionDocumentFailureCode failureCode(NotionApiFailure failure) {
        return switch (failure) {
            case BAD_REQUEST -> NotionDocumentFailureCode.BAD_REQUEST;
            case UNAUTHORIZED -> NotionDocumentFailureCode.AUTHENTICATION_REQUIRED;
            case FORBIDDEN -> NotionDocumentFailureCode.ACCESS_DENIED;
            case NOT_FOUND -> NotionDocumentFailureCode.RESOURCE_NOT_FOUND;
            case RATE_LIMITED -> NotionDocumentFailureCode.RATE_LIMITED;
            case PROVIDER_UNAVAILABLE -> NotionDocumentFailureCode.PROVIDER_UNAVAILABLE;
            case NETWORK_ERROR -> NotionDocumentFailureCode.NETWORK_ERROR;
            case INVALID_RESPONSE -> NotionDocumentFailureCode.INVALID_RESPONSE;
            case CONFLICT, UNKNOWN_PROVIDER_ERROR -> NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR;
        };
    }

    private static NotionDocumentCreationException conflict(String message) {
        return new NotionDocumentCreationException(CONFLICT, message);
    }

    // ponytail: the durable row already records the safe failure classification; discarding the raw
    // provider cause here prevents the generic 5xx handler from logging response bodies or tokens.
    private static NotionDocumentCreationException safeException(
            HttpStatus status,
            String message
    ) {
        return new NotionDocumentCreationException(status, message);
    }
}
