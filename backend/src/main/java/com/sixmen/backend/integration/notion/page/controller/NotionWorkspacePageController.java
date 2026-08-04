package com.sixmen.backend.integration.notion.page.controller;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.service.NotionWorkspacePageService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Workspace 공용 페이지 검색과 분류를 제공하는 무버전 REST 엔드포인트.
 *
 * <p>JWT principal의 사용자 ID와 URL의 workspaceId를 가공하지 않고 서비스에 전달한다.
 * 멤버십·OWNER 권한 판정은 컨트롤러가 아닌 서비스의 공통 Workspace 권한 게이트가 담당한다.
 */
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/integrations/notion/pages")
@RequiredArgsConstructor
public class NotionWorkspacePageController {

    private final NotionWorkspacePageService workspacePageService;

    /** Notion 검색 결과에 팀 공용 분류를 합쳐 cursor 기반으로 반환한다. */
    @GetMapping
    public ApiResponse<NotionPageSearchResponse> search(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int pageSize) {
        if (pageSize < 1 || pageSize > 100) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "pageSize는 1 이상 100 이하여야 합니다.");
        }
        return ApiResponse.success(workspacePageService.search(userId, workspaceId, query, cursor, pageSize));
    }

    /** 특정 공용 분류에 등록된 페이지 목록을 현재 Notion 표시 정보와 함께 반환한다. */
    @GetMapping("/registered")
    public ApiResponse<List<NotionPageResponse>> listRegistered(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @RequestParam NotionPageCategory category) {
        return ApiResponse.success(workspacePageService.listRegistered(userId, workspaceId, category));
    }

    /** Notion이 렌더링한 페이지 Markdown을 후처리 없이 반환한다. */
    @GetMapping("/{pageId}/markdown")
    public ApiResponse<NotionPageMarkdownResponse> retrieveMarkdown(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable String pageId) {
        return ApiResponse.success(workspacePageService.retrieveMarkdown(userId, workspaceId, pageId));
    }

    /** OWNER가 하나의 Notion 페이지에 대한 favorite·important 공용 상태를 교체한다. */
    @PutMapping("/{pageId}/preference")
    public ApiResponse<NotionPageResponse> updatePreference(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable String pageId,
            @Valid @RequestBody NotionPagePreferenceRequest request) {
        return ApiResponse.success(workspacePageService.updatePreference(userId, workspaceId, pageId, request));
    }
}
