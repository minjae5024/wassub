package com.sixmen.backend.integration.notion.database.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseBootstrapRequest;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseBootstrapResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseItemResponse;
import com.sixmen.backend.integration.notion.database.dto.NotionDatabaseStatusResponse;
import com.sixmen.backend.integration.notion.database.service.NotionDatabaseBootstrapService;
import com.sixmen.backend.integration.notion.database.service.NotionDatabaseQueryService;
import com.sixmen.backend.integration.notion.database.service.NotionDatabaseStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** OWNER가 선택한 부모 페이지에 Workspace 기본 Database를 준비하는 무버전 REST 엔드포인트다. */
@Tag(name = "Notion Database", description = "Workspace 기본 Database 관리 API")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/databases")
@RequiredArgsConstructor
public class NotionDatabaseController {

    private final NotionDatabaseBootstrapService bootstrapService;
    private final NotionDatabaseQueryService queryService;
    private final NotionDatabaseStatusService statusService;

    /** OWNER와 MEMBER에게 provider 호출 없이 네 고정 목적의 저장 상태를 반환한다. */
    @Operation(summary = "Notion Database 상태 조회", description = "Workspace 멤버가 네 기본 Database의 저장 상태를 조회합니다.")
    @GetMapping
    public ApiResponse<NotionDatabaseStatusResponse> getStatus(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(statusService.getStatus(userId, workspaceId));
    }

    /** MEMBER에게 provider 호출 없이 저장된 Database 매핑을 반환한다. */
    @Operation(summary = "저장된 Notion Database 조회", description = "Workspace에 저장된 Notion Database 매핑을 조회합니다.")
    @GetMapping("/registered")
    public ApiResponse<List<NotionDatabaseItemResponse>> listRegistered(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(queryService.list(userId, workspaceId));
    }

    /** JWT principal과 팀 경로를 서비스 권한 경계에 전달하고 목적별 처리 결과를 반환한다. */
    @Operation(summary = "기본 Notion Database 생성", description = "OWNER 전용으로 네 기본 Database를 멱등하게 준비합니다.")
    @PostMapping
    public ApiResponse<NotionDatabaseBootstrapResponse> bootstrap(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody NotionDatabaseBootstrapRequest request
    ) {
        return ApiResponse.success(bootstrapService.bootstrap(userId, workspaceId, request.parentPageId()));
    }
}
