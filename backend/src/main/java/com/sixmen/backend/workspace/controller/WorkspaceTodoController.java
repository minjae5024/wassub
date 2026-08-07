package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.dto.WorkspaceTodoRequest;
import com.sixmen.backend.workspace.dto.WorkspaceTodoResponse;
import com.sixmen.backend.workspace.dto.WorkspaceTodoUpdateRequest;
import com.sixmen.backend.workspace.service.WorkspaceTodoService;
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
 * 팀 공용 To-Do 체크리스트 API. 워크스페이스 <b>멤버 전원</b>이 호출한다(읽기·쓰기 모두). 비멤버는 403.
 */
@Tag(name = "Workspace Todos", description = "팀 공용 To-Do 체크리스트 API")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/todos")
@RequiredArgsConstructor
public class WorkspaceTodoController {

    private final WorkspaceTodoService todoService;

    @Operation(summary = "할 일 목록 조회", description = "워크스페이스의 할 일을 표시 순서대로 반환한다. 멤버 전원 호출 가능.")
    @GetMapping
    public ApiResponse<List<WorkspaceTodoResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(todoService.list(userId, workspaceId));
    }

    @Operation(summary = "할 일 추가", description = "새 할 일을 맨 뒤 순서로 추가한다. 마감일은 선택. 개수 상한 초과 시 409. 멤버 전원 호출 가능.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WorkspaceTodoResponse> create(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody WorkspaceTodoRequest request
    ) {
        return ApiResponse.success(201, "할 일을 추가했습니다.", todoService.create(userId, workspaceId, request));
    }

    @Operation(summary = "할 일 수정", description = "내용·마감일 수정과 완료 토글을 처리한다. 다른 워크스페이스의 할 일이면 404. 멤버 전원 호출 가능.")
    @PatchMapping("/{todoId}")
    public ApiResponse<WorkspaceTodoResponse> update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long todoId,
            @Valid @RequestBody WorkspaceTodoUpdateRequest request
    ) {
        return ApiResponse.success(todoService.update(userId, workspaceId, todoId, request));
    }

    @Operation(summary = "할 일 삭제", description = "할 일을 삭제한다. 다른 워크스페이스의 할 일이면 404. 멤버 전원 호출 가능.")
    @DeleteMapping("/{todoId}")
    public ApiResponse<Void> delete(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long todoId
    ) {
        todoService.delete(userId, workspaceId, todoId);
        return ApiResponse.empty();
    }
}
