package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.dto.PollCreateRequest;
import com.sixmen.backend.workspace.dto.PollDetailResponse;
import com.sixmen.backend.workspace.dto.PollListResponse;
import com.sixmen.backend.workspace.dto.PollVoteRequest;
import com.sixmen.backend.workspace.service.PollService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 워크스페이스 팀 투표 API.
 *
 * <p>조회·생성·투표는 워크스페이스 <b>멤버 전원</b>이 호출할 수 있다. 삭제는 <b>생성자 또는 OWNER</b>만.
 * 비멤버는 403.
 */
@Tag(name = "Workspace Polls", description = "워크스페이스 팀 투표 API")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/polls")
@RequiredArgsConstructor
public class PollController {

    private final PollService pollService;

    @Operation(summary = "투표 목록 조회", description = "종료된 '결과'와 진행 중 투표를 나눠 반환한다. 멤버 전원 호출 가능.")
    @GetMapping
    public ApiResponse<PollListResponse> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(pollService.list(userId, workspaceId));
    }

    @Operation(summary = "투표 상세 조회", description = "항목별 집계와 내 선택을 반환한다. 다른 워크스페이스의 투표면 404. 멤버 전원 호출 가능.")
    @GetMapping("/{pollId}")
    public ApiResponse<PollDetailResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long pollId
    ) {
        return ApiResponse.success(pollService.detail(userId, workspaceId, pollId));
    }

    @Operation(summary = "투표 생성", description = "항목 2~10개와 종료 시각으로 투표를 만든다. 복수 선택·익명 설정 가능. 멤버 전원 호출 가능.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PollDetailResponse> create(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody PollCreateRequest request
    ) {
        return ApiResponse.success(201, "투표를 생성했습니다.", pollService.create(userId, workspaceId, request));
    }

    @Operation(summary = "투표하기", description = "선택 항목으로 투표한다(재투표 시 기존 선택 교체). 종료된 투표면 409, 단일 선택에 2개 이상이면 400. 멤버 전원 호출 가능.")
    @PostMapping("/{pollId}/votes")
    public ApiResponse<PollDetailResponse> vote(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long pollId,
            @Valid @RequestBody PollVoteRequest request
    ) {
        return ApiResponse.success(pollService.vote(userId, workspaceId, pollId, request));
    }

    @Operation(summary = "투표 삭제", description = "투표를 삭제한다. 생성자 또는 OWNER만 가능하며 아니면 403. 다른 워크스페이스면 404.")
    @DeleteMapping("/{pollId}")
    public ApiResponse<Void> delete(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable Long pollId
    ) {
        pollService.delete(userId, workspaceId, pollId);
        return ApiResponse.empty();
    }
}
