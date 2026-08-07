package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.dto.WorkspaceLinkReorderRequest;
import com.sixmen.backend.workspace.dto.WorkspaceLinkRequest;
import com.sixmen.backend.workspace.dto.WorkspaceLinkResponse;
import com.sixmen.backend.workspace.service.WorkspaceLinkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 워크스페이스 외부 링크 관리 API. 대시보드 상단 바에 표시할 팀 공용 링크를 CRUD한다.
 *
 * <p>워크스페이스 <b>멤버 전원</b>이 호출할 수 있다(읽기·쓰기 모두). 비멤버는 403.
 */
@Tag(name = "Workspace Links", description = "워크스페이스 외부 링크 관리 API")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/links")
@RequiredArgsConstructor
public class WorkspaceLinkController {

    private final WorkspaceLinkService linkService;

    @Operation(summary = "링크 목록 조회", description = "워크스페이스에 저장된 외부 링크를 표시 순서대로 반환한다. 멤버 전원 호출 가능.")
    @GetMapping
    public ApiResponse<List<WorkspaceLinkResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(linkService.list(userId, workspaceId));
    }

    @Operation(summary = "링크 추가", description = "새 링크를 맨 뒤 순서로 추가한다. http/https URL만 허용하며 개수 상한을 초과하면 409. 멤버 전원 호출 가능.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkspaceLinkResponse> create(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody WorkspaceLinkRequest request
    ) {
        return ApiResponse.success(201, "링크를 추가했습니다.", linkService.create(userId, workspaceId, request));
    }

    @Operation(summary = "링크 수정", description = "링크의 이름과 URL을 수정한다. 다른 워크스페이스의 링크면 404. 멤버 전원 호출 가능.")
    @PatchMapping("/{linkId}")
    public ApiResponse<WorkspaceLinkResponse> update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long linkId,
            @Valid @RequestBody WorkspaceLinkRequest request
    ) {
        return ApiResponse.success(linkService.update(userId, workspaceId, linkId, request));
    }

    @Operation(summary = "링크 삭제", description = "링크를 삭제한다. 다른 워크스페이스의 링크면 404. 멤버 전원 호출 가능.")
    @DeleteMapping("/{linkId}")
    public ApiResponse<Void> delete(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long linkId
    ) {
        linkService.delete(userId, workspaceId, linkId);
        return ApiResponse.empty();
    }

    @Operation(summary = "링크 순서 변경", description = "요청한 ID 순서대로 표시 순서를 재정렬하고, 갱신된 목록을 반환한다. 멤버 전원 호출 가능.")
    @PatchMapping("/order")
    public ApiResponse<List<WorkspaceLinkResponse>> reorder(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody WorkspaceLinkReorderRequest request
    ) {
        return ApiResponse.success(linkService.reorder(userId, workspaceId, request.orderedIds()));
    }
}
