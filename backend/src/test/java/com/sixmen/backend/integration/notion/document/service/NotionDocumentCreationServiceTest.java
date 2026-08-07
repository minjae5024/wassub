package com.sixmen.backend.integration.notion.document.service;

import static com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus.ACTIVE;
import static com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus.FAILED;
import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.DAILY_SCRUM;
import static com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose.MEETING;
import static com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus.COMPLETED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.GlobalExceptionHandler;
import com.sixmen.backend.integration.notion.client.NotionApiException;
import com.sixmen.backend.integration.notion.client.NotionApiFailure;
import com.sixmen.backend.integration.notion.client.NotionCreatedPage;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMapping;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabaseMappingStatus;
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
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class NotionDocumentCreationServiceTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-08-01T15:30:00Z"), ZoneId.of("Asia/Seoul"));
    private static final String TITLE = "회의록 - 2026-08-02";
    private static final String MARKDOWN = "\n# 회의록\n\n  끝  \n";

    @Mock private WorkspaceAuthorizationService authorizationService;
    @Mock private NotionDatabaseMappingRepository mappingRepository;
    @Mock private NotionTemplateSettingRepository templateRepository;
    @Mock private NotionDocumentCreationStateService stateService;
    @Mock private NotionApiService notionApiService;

    private NotionDocumentCreationService service;
    private NotionDatabaseMapping mapping;
    private NotionTemplateSetting template;
    private NotionDocumentCreation processing;

    @BeforeEach
    void setUp() {
        service = new NotionDocumentCreationService(
                authorizationService, mappingRepository, templateRepository,
                stateService, notionApiService, CLOCK);
        mapping = mapping(10L, MEETING, ACTIVE, "ds-1");
        template = template(10L, MEETING, 30L, MARKDOWN);
        processing = creation("request-1");
    }

    @Test
    void newClaimCreatesPageFromStoredMarkdownAndCompletesBeforeReturning() {
        arrangePreconditions();
        when(stateService.claim(10L, 20L, MEETING, 30L, 40L, "request-1", TITLE))
                .thenReturn(new NotionDocumentCreationClaim(processing, NotionDocumentClaimDisposition.NEW));
        when(notionApiService.createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN))
                .thenReturn(new NotionCreatedPage("page-1", "https://www.notion.so/page-1"));
        NotionDocumentCreation completed = completedCreation();
        when(stateService.complete(100L, "page-1", "https://www.notion.so/page-1"))
                .thenReturn(completed);

        NotionDocumentCreateResponse result = service.create(
                20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING));

        assertThat(result).isEqualTo(new NotionDocumentCreateResponse(
                100L, MEETING, TITLE, COMPLETED, "page-1",
                "https://www.notion.so/page-1", false));
        verify(authorizationService).requireMember(20L, 10L);
        verify(notionApiService).createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN);
        InOrder order = inOrder(notionApiService, stateService);
        order.verify(notionApiService).createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN);
        order.verify(stateService).complete(100L, "page-1", "https://www.notion.so/page-1");
    }

    @Test
    void replayReturnsStoredCompletedResultWithoutCallingNotion() {
        arrangePreconditions();
        NotionDocumentCreation completed = completedCreation();
        when(stateService.claim(10L, 20L, MEETING, 30L, 40L, "request-1", TITLE))
                .thenReturn(new NotionDocumentCreationClaim(completed, NotionDocumentClaimDisposition.REPLAYED));

        NotionDocumentCreateResponse result = service.create(
                20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING));

        assertThat(result.replayed()).isTrue();
        assertThat(result.status()).isEqualTo(COMPLETED);
        assertThat(result.notionPageId()).isEqualTo("page-1");
        verifyNoInteractions(notionApiService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nonNewClaims")
    void nonNewClaimReturnsConflictWithoutCallingNotion(
            String name, NotionDocumentClaimDisposition disposition, String message) {
        arrangePreconditions();
        when(stateService.claim(10L, 20L, MEETING, 30L, 40L, "request-1", TITLE))
                .thenReturn(new NotionDocumentCreationClaim(processing, disposition));

        assertThatThrownBy(() -> service.create(
                20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING)))
                .isInstanceOfSatisfying(NotionDocumentCreationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception).hasMessage(message);
                });
        verifyNoInteractions(notionApiService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidMappings")
    void invalidMappingIsRejectedBeforeTemplateLookupOrClaim(
            String name, NotionDatabaseMapping candidate) {
        when(mappingRepository.findByWorkspaceIdAndPurpose(10L, MEETING))
                .thenReturn(Optional.ofNullable(candidate));

        assertConflict(() -> service.create(
                20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING)));

        verifyNoInteractions(templateRepository, stateService, notionApiService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTemplates")
    void invalidTemplateIsRejectedBeforeClaim(
            String name, NotionTemplateSetting candidate) {
        when(mappingRepository.findByWorkspaceIdAndPurpose(10L, MEETING))
                .thenReturn(Optional.of(mapping));
        when(templateRepository.findByWorkspaceIdAndPurpose(10L, MEETING))
                .thenReturn(Optional.ofNullable(candidate));

        assertConflict(() -> service.create(
                20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING)));

        verifyNoInteractions(stateService, notionApiService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("confirmedFailures")
    void confirmedProviderFailureIsPersistedBeforeSafeException(
            String name, NotionApiFailure failure, NotionDocumentFailureCode code, HttpStatus status) {
        arrangeNewClaim();
        NotionApiException providerException = new NotionApiException(
                failure, new IllegalStateException("secret provider response"));
        when(notionApiService.createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN))
                .thenThrow(providerException);

        assertThatThrownBy(this::create)
                .isInstanceOfSatisfying(NotionDocumentCreationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(status);
                    assertThat(exception.getMessage()).doesNotContain("secret provider response");
                    assertThat(exception).hasNoCause();
                });

        InOrder order = inOrder(notionApiService, stateService);
        order.verify(notionApiService).createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN);
        order.verify(stateService).fail(100L, code);
        verify(stateService, never()).requireReconciliation(100L, code);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("uncertainFailures")
    void uncertainProviderFailureRequiresReconciliationBeforeSafeException(
            String name, NotionApiFailure failure, NotionDocumentFailureCode code) {
        arrangeNewClaim();
        NotionApiException providerException = new NotionApiException(
                failure, new IllegalStateException("secret provider response"));
        when(notionApiService.createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN))
                .thenThrow(providerException);

        assertThatThrownBy(this::create)
                .isInstanceOfSatisfying(NotionDocumentCreationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("secret provider response");
                });

        InOrder order = inOrder(notionApiService, stateService);
        order.verify(notionApiService).createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN);
        order.verify(stateService).requireReconciliation(100L, code);
        verify(stateService, never()).fail(100L, code);
    }

    @Test
    void unavailableConnectionPersistsAuthenticationFailureBeforeConflict() {
        arrangeNewClaim();
        when(notionApiService.createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN))
                .thenThrow(new NotionConnectionUnavailableException());

        assertThatThrownBy(this::create)
                .isInstanceOfSatisfying(NotionDocumentCreationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception.getMessage()).doesNotContain("token");
                });

        InOrder order = inOrder(notionApiService, stateService);
        order.verify(notionApiService).createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN);
        order.verify(stateService).fail(100L, NotionDocumentFailureCode.AUTHENTICATION_REQUIRED);
    }

    @Test
    void unknownRuntimeFailureRequiresReconciliationWithoutLeakingItsMessage() {
        arrangeNewClaim();
        RuntimeException unknown = new RuntimeException("raw secret exception");
        when(notionApiService.createPage(10L, "ds-1", "회의명", TITLE, MARKDOWN))
                .thenThrow(unknown);

        assertThatThrownBy(this::create)
                .isInstanceOfSatisfying(NotionDocumentCreationException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("raw secret exception");
                    assertThat(exception).hasNoCause();
                });
        verify(stateService).requireReconciliation(
                100L, NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR);
    }

    /**
     * Verifies the complete document boundary-to-handler path, because a safe response message is
     * insufficient when the generic 5xx business handler writes the exception cause chain.
     */
    @Test
    void providerCauseDoesNotReachBusinessExceptionLogs(CapturedOutput output) {
        arrangeNewClaim();
        String providerSecret = "secret provider response";
        when(notionApiService.createPage(10L, "ds-1", MEETING.titlePropertyName(), TITLE, MARKDOWN))
                .thenThrow(new NotionApiException(
                        NotionApiFailure.UNKNOWN_PROVIDER_ERROR,
                        new IllegalStateException(providerSecret)));

        NotionDocumentCreationException exception = org.assertj.core.api.Assertions
                .catchThrowableOfType(NotionDocumentCreationException.class, this::create);
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/api/workspaces/10/integrations/notion/documents");

        new GlobalExceptionHandler().handleBusiness(exception, request);

        assertThat(output.getAll()).doesNotContain(providerSecret);
    }

    private void arrangePreconditions() {
        when(mappingRepository.findByWorkspaceIdAndPurpose(10L, MEETING))
                .thenReturn(Optional.of(mapping));
        when(templateRepository.findByWorkspaceIdAndPurpose(10L, MEETING))
                .thenReturn(Optional.of(template));
    }

    private void arrangeNewClaim() {
        arrangePreconditions();
        when(stateService.claim(10L, 20L, MEETING, 30L, 40L, "request-1", TITLE))
                .thenReturn(new NotionDocumentCreationClaim(processing, NotionDocumentClaimDisposition.NEW));
    }

    private NotionDocumentCreateResponse create() {
        return service.create(20L, 10L, "request-1", new NotionDocumentCreateRequest(MEETING));
    }

    private void assertConflict(Runnable invocation) {
        assertThatThrownBy(invocation::run)
                .isInstanceOfSatisfying(NotionDocumentCreationException.class,
                        exception -> assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    private NotionDocumentCreation completedCreation() {
        NotionDocumentCreation completed = creation("request-1");
        completed.complete("page-1", "https://www.notion.so/page-1", CLOCK);
        return completed;
    }

    private NotionDocumentCreation creation(String key) {
        NotionDocumentCreation result = NotionDocumentCreation.start(
                10L, 20L, MEETING, 30L, 40L, key, TITLE, CLOCK);
        ReflectionTestUtils.setField(result, "id", 100L);
        return result;
    }

    private static NotionDatabaseMapping mapping(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            NotionDatabaseMappingStatus status,
            String dataSourceId) {
        NotionDatabaseMapping result = NotionDatabaseMapping.create(workspaceId, purpose, "parent-1", CLOCK);
        ReflectionTestUtils.setField(result, "id", 30L);
        ReflectionTestUtils.setField(result, "status", status);
        ReflectionTestUtils.setField(result, "dataSourceId", dataSourceId);
        return result;
    }

    private static NotionTemplateSetting template(
            Long workspaceId,
            NotionDatabasePurpose purpose,
            Long mappingId,
            String markdown) {
        NotionTemplateSetting result = NotionTemplateSetting.create(
                workspaceId, purpose, mappingId, "회의록", markdown);
        ReflectionTestUtils.setField(result, "id", 40L);
        return result;
    }

    private static Stream<Arguments> nonNewClaims() {
        return Stream.of(
                Arguments.of("processing", NotionDocumentClaimDisposition.IN_PROGRESS,
                        "동일한 요청을 처리하고 있습니다."),
                Arguments.of("reconciliation", NotionDocumentClaimDisposition.RECONCILIATION_REQUIRED,
                        "문서 생성 결과 확인이 필요합니다."),
                Arguments.of("request conflict", NotionDocumentClaimDisposition.REQUEST_CONFLICT,
                        "동일한 멱등키의 요청 내용이 다릅니다."));
    }

    private static Stream<Arguments> invalidMappings() {
        return Stream.of(
                Arguments.of("missing", null),
                Arguments.of("inactive", mapping(10L, MEETING, FAILED, "ds-1")),
                Arguments.of("blank data source", mapping(10L, MEETING, ACTIVE, " ")),
                Arguments.of("wrong workspace", mapping(11L, MEETING, ACTIVE, "ds-1")),
                Arguments.of("wrong purpose", mapping(10L, DAILY_SCRUM, ACTIVE, "ds-1")));
    }

    private static Stream<Arguments> invalidTemplates() {
        return Stream.of(
                Arguments.of("missing", null),
                Arguments.of("wrong mapping", template(10L, MEETING, 31L, MARKDOWN)),
                Arguments.of("wrong workspace", template(11L, MEETING, 30L, MARKDOWN)),
                Arguments.of("wrong purpose", template(10L, DAILY_SCRUM, 30L, MARKDOWN)));
    }

    private static Stream<Arguments> confirmedFailures() {
        return Stream.of(
                Arguments.of("bad request", NotionApiFailure.BAD_REQUEST,
                        NotionDocumentFailureCode.BAD_REQUEST, HttpStatus.BAD_GATEWAY),
                Arguments.of("unauthorized", NotionApiFailure.UNAUTHORIZED,
                        NotionDocumentFailureCode.AUTHENTICATION_REQUIRED, HttpStatus.BAD_GATEWAY),
                Arguments.of("forbidden", NotionApiFailure.FORBIDDEN,
                        NotionDocumentFailureCode.ACCESS_DENIED, HttpStatus.BAD_GATEWAY),
                Arguments.of("not found", NotionApiFailure.NOT_FOUND,
                        NotionDocumentFailureCode.RESOURCE_NOT_FOUND, HttpStatus.BAD_GATEWAY),
                Arguments.of("rate limited", NotionApiFailure.RATE_LIMITED,
                        NotionDocumentFailureCode.RATE_LIMITED, HttpStatus.SERVICE_UNAVAILABLE));
    }

    private static Stream<Arguments> uncertainFailures() {
        return Stream.of(
                Arguments.of("provider unavailable", NotionApiFailure.PROVIDER_UNAVAILABLE,
                        NotionDocumentFailureCode.PROVIDER_UNAVAILABLE),
                Arguments.of("network", NotionApiFailure.NETWORK_ERROR,
                        NotionDocumentFailureCode.NETWORK_ERROR),
                Arguments.of("invalid response", NotionApiFailure.INVALID_RESPONSE,
                        NotionDocumentFailureCode.INVALID_RESPONSE),
                Arguments.of("conflict", NotionApiFailure.CONFLICT,
                        NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR),
                Arguments.of("unknown provider", NotionApiFailure.UNKNOWN_PROVIDER_ERROR,
                        NotionDocumentFailureCode.UNKNOWN_PROVIDER_ERROR));
    }
}
