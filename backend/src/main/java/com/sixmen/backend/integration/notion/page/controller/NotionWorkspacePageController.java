package com.sixmen.backend.integration.notion.page.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.notion.page.domain.NotionPageCategory;
import com.sixmen.backend.integration.notion.page.dto.NotionPagePreferenceRequest;
import com.sixmen.backend.integration.notion.page.dto.NotionPageMarkdownResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageResponse;
import com.sixmen.backend.integration.notion.page.dto.NotionPageSearchResponse;
import com.sixmen.backend.integration.notion.page.service.NotionWorkspacePageService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

    /** 접근 가능한 일반 Page를 최근 수정 순으로 최대 20개 반환한다. */
    @GetMapping
    public ApiResponse<NotionPageSearchResponse> search(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId) {
        return ApiResponse.success(workspacePageService.search(userId, workspaceId));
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

    /** 멤버가 개인 favorite 또는 공용 important 상태 하나를 변경한다. */
    @Operation(
            summary = "Notion 페이지 분류 변경",
            description = "favorite 또는 important 중 정확히 하나만 전달합니다. favorite은 현재 인증 "
                    + "사용자의 개인 즐겨찾기이고 important는 Workspace 공용 중요문서입니다. 응답은 현재 "
                    + "사용자 기준 favorite과 공용 important를 모두 유지합니다.")
    @PutMapping("/{pageId}/preference")
    public ApiResponse<NotionPageResponse> updatePreference(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable String pageId,
            @Valid @RequestBody NotionPagePreferenceRequest request) {
        return ApiResponse.success(workspacePageService.updatePreference(userId, workspaceId, pageId, request));
    }
}
