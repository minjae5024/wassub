package com.sixmen.backend.integration.notion.document.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.security.JwtTokenProvider;
import com.sixmen.backend.integration.notion.database.domain.NotionDatabasePurpose;
import com.sixmen.backend.integration.notion.document.domain.NotionDocumentCreationStatus;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateRequest;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateResponse;
import com.sixmen.backend.integration.notion.document.service.NotionDocumentCreationService;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotionDocumentControllerTest {

    private static final String PATH = "/api/workspaces/10/integrations/notion/documents";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private NotionDocumentCreationService service;

    private Long userId;
    private String accessToken;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.create(
                "notion-document-controller-user", "notion-document-controller@example.com"));
        userId = user.getId();
        accessToken = jwtTokenProvider.generateAccessToken(user);
    }

    @Test
    void firstCreationReturnsCreated() throws Exception {
        when(service.create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING)))
                .thenReturn(response(false));

        mockMvc.perform(createRequest("request-1", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.creationId").value(100))
                .andExpect(jsonPath("$.data.replayed").value(false));

        verify(service).create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING));
    }

    @Test
    void trimsIdempotencyKeyBeforeCallingService() throws Exception {
        when(service.create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING)))
                .thenReturn(response(false));

        mockMvc.perform(createRequest("  request-1  ", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isCreated());

        verify(service).create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING));
    }

    @Test
    void validatesIdempotencyKeyLengthAfterTrimming() throws Exception {
        String normalizedKey = "x".repeat(128);
        when(service.create(userId, 10L, normalizedKey, new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING)))
                .thenReturn(response(false));

        mockMvc.perform(createRequest(" " + normalizedKey + " ", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isCreated());

        verify(service).create(userId, 10L, normalizedKey, new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING));
    }

    @Test
    void replayReturnsOk() throws Exception {
        when(service.create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING)))
                .thenReturn(response(true));

        mockMvc.perform(createRequest("request-1", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.replayed").value(true));
    }

    @Test
    void missingIdempotencyKeyReturnsBadRequest() throws Exception {
        mockMvc.perform(post(PATH).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void blankIdempotencyKeyReturnsBadRequestWithoutCallingService() throws Exception {
        mockMvc.perform(createRequest("   ", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void oversizedIdempotencyKeyReturnsBadRequestWithoutCallingService() throws Exception {
        mockMvc.perform(createRequest("x".repeat(129), "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void missingPurposeReturnsBadRequestWithoutCallingService() throws Exception {
        mockMvc.perform(createRequest("request-1", "{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void unknownPurposeReturnsBadRequestWithoutCallingService() throws Exception {
        mockMvc.perform(createRequest("request-1", "{\"purpose\":\"UNKNOWN\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void requestWithoutBearerTokenReturnsUnauthorized() throws Exception {
        mockMvc.perform(post(PATH).header("Idempotency-Key", "request-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void forbiddenServiceErrorPreservesStatus() throws Exception {
        assertServiceError(HttpStatus.FORBIDDEN, 403);
    }

    @Test
    void conflictServiceErrorPreservesStatus() throws Exception {
        assertServiceError(HttpStatus.CONFLICT, 409);
    }

    @Test
    void confirmedProviderServiceErrorPreservesBadGatewayStatus() throws Exception {
        assertServiceError(HttpStatus.BAD_GATEWAY, 502);
    }

    @Test
    void uncertainProviderServiceErrorPreservesServiceUnavailableStatus() throws Exception {
        assertServiceError(HttpStatus.SERVICE_UNAVAILABLE, 503);
    }

    @Test
    void versionedPathIsNotMapped() throws Exception {
        mockMvc.perform(post("/api/v1/workspaces/10/integrations/notion/documents")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .header("Idempotency-Key", "request-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"purpose\":\"MEETING\"}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(service);
    }

    private void assertServiceError(HttpStatus serviceStatus, int expectedStatus) throws Exception {
        when(service.create(userId, 10L, "request-1", new NotionDocumentCreateRequest(NotionDatabasePurpose.MEETING)))
                .thenThrow(new BusinessException(serviceStatus, "safe error"));

        mockMvc.perform(createRequest("request-1", "{\"purpose\":\"MEETING\"}"))
                .andExpect(status().is(expectedStatus));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder createRequest(
            String idempotencyKey, String body) {
        return post(PATH).header(HttpHeaders.AUTHORIZATION, bearer())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private NotionDocumentCreateResponse response(boolean replayed) {
        return new NotionDocumentCreateResponse(100L, NotionDatabasePurpose.MEETING, "Meeting",
                NotionDocumentCreationStatus.COMPLETED, "page-1", "https://notion.so/page-1", replayed);
    }

    private String bearer() {
        return "Bearer " + accessToken;
    }
}
