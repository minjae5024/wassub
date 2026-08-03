package com.sixmen.backend.integration.notion.document.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateRequest;
import com.sixmen.backend.integration.notion.document.dto.NotionDocumentCreateResponse;
import com.sixmen.backend.integration.notion.document.service.NotionDocumentCreationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@Tag(name = "Notion Document", description = "Workspace Notion document creation API")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/documents")
@RequiredArgsConstructor
public class NotionDocumentController {

    private final NotionDocumentCreationService service;

    @Operation(summary = "Create a Notion document")
    @PostMapping
    public ResponseEntity<ApiResponse<NotionDocumentCreateResponse>> create(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody NotionDocumentCreateRequest request
    ) {
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        NotionDocumentCreateResponse response = service.create(userId, workspaceId, normalizedKey, request);
        // ponytail: a replay observes the durable result without creating a new provider-side document.
        HttpStatus status = response.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(
                ApiResponse.success(status.value(), status.getReasonPhrase(), response));
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        // ponytail: reject malformed keys at HTTP ingress so they never become durable idempotency state.
        String normalizedKey = idempotencyKey.trim();
        if (normalizedKey.isEmpty() || normalizedKey.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        }
        return normalizedKey;
    }
}
