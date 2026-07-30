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

/** 인증된 사용자의 Notion 연결 정보를 조회하거나 진단한다. GET /connection은 DB만 조회하고, /diagnosis는 Notion API를 호출한다. */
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

    /** JWT principal로만 연결 소유자를 정하고 공개 가능한 bot/workspace 정보만 반환한다. */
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
     * 요청에 실린 userId는 조작할 수 있으므로 사용하지 않고, JWT 필터가 검증해 넣은 principal로만 연결 해제 소유자를 결정한다.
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
