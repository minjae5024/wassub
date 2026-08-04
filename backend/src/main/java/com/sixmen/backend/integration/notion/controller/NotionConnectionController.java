package com.sixmen.backend.integration.notion.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.client.NotionBotUser;
import com.sixmen.backend.integration.notion.service.NotionApiService;
import com.sixmen.backend.integration.notion.service.NotionConnectionDisconnectService;
import com.sixmen.backend.integration.notion.service.NotionConnectionQueryService;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

/** 인증된 Workspace 멤버가 공유 Notion 연결을 조회·진단하고 OWNER가 해제하는 HTTP 경계다. */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/connection")
@RequiredArgsConstructor
public class NotionConnectionController {

    private final NotionApiService notionApiService;
    private final NotionConnectionDisconnectService disconnectService;
    private final NotionConnectionQueryService notionConnectionQueryService;
    private final WorkspaceAuthorizationService authorizationService;

    @GetMapping
    public ApiResponse<NotionConnectionResponse> getConnection(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        authorizationService.requireMember(userId, workspaceId);
        return ApiResponse.success(NotionConnectionResponse.from(
                notionConnectionQueryService.getConnection(workspaceId)
        ));
    }

    /** JWT principal의 멤버십을 검증하고 공개 가능한 bot/workspace 정보만 반환한다. */
    @GetMapping("/diagnosis")
    public ApiResponse<NotionConnectionDiagnosisResponse> diagnose(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        authorizationService.requireMember(userId, workspaceId);
        NotionBotUser botUser = notionApiService.retrieveCurrentBot(workspaceId);
        return ApiResponse.success(NotionConnectionDiagnosisResponse.from(botUser));
    }

    /**
     * JWT 필터가 검증한 principal이 해당 WASSUB Workspace OWNER일 때만 공유 연결을 해제한다.
     * Service가 정상 해제와 기존 미연결 상태를 모두 멱등성 성공으로 처리하므로, 외부에는 정보를 반환하지 않는 204만 제공한다.
     */
    @DeleteMapping
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        authorizationService.requireOwner(userId, workspaceId);
        disconnectService.disconnect(workspaceId);
        return ResponseEntity.noContent().build();
    }
}
