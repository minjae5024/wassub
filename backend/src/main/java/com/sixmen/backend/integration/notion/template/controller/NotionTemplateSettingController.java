package com.sixmen.backend.integration.notion.template.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingRequest;
import com.sixmen.backend.integration.notion.template.dto.NotionTemplateSettingResponse;
import com.sixmen.backend.integration.notion.template.service.NotionTemplateSettingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notion Template", description = "Workspace Notion document template setting API")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/templates")
@RequiredArgsConstructor
public class NotionTemplateSettingController {

    private final NotionTemplateSettingService templateSettingService;

    @Operation(summary = "List Notion document template settings")
    @GetMapping
    public ApiResponse<List<NotionTemplateSettingResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(templateSettingService.list(userId, workspaceId));
    }

    @Operation(summary = "Save Notion document template setting")
    @PutMapping
    public ApiResponse<NotionTemplateSettingResponse> update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody NotionTemplateSettingRequest request
    ) {
        return ApiResponse.success(templateSettingService.update(userId, workspaceId, request));
    }
}
