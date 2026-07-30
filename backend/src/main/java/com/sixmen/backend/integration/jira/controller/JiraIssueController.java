package com.sixmen.backend.integration.jira.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.integration.jira.dto.JiraIssueDetailResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkIssueResponse;
import com.sixmen.backend.integration.jira.dto.MyWorkResponse;
import com.sixmen.backend.integration.jira.dto.TransitionRequest;
import com.sixmen.backend.integration.jira.service.JiraIssueDetailService;
import com.sixmen.backend.integration.jira.service.JiraIssueTransitionService;
import com.sixmen.backend.integration.jira.service.JiraMyWorkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 작업 칸반 · 이슈 상세 · 칸반 상태 변경.
 *
 * <p>사용자 식별은 항상 JWT에서 복원한다 — <b>userId를 경로·본문·쿼리로 받지 않는다.</b> 남의
 * 내부 ID를 넘겨 조회하는 경로를 만들지 않기 위해서다.
 *
 * <p>미연동 상태에서 호출하면 {@code 404 "Jira 연동이 필요합니다."}로 응답한다.
 */
@Tag(name = "Jira 이슈")
@RestController
@RequestMapping("/api/jira")
@RequiredArgsConstructor
public class JiraIssueController {

    private final JiraMyWorkService myWorkService;
    private final JiraIssueDetailService issueDetailService;
    private final JiraIssueTransitionService transitionService;
    private final CurrentUserResolver currentUserResolver;

    @Operation(summary = "내 작업 칸반",
            description = "활성 스프린트에서 나에게 할당된 이슈를 반환한다. 활성 스프린트가 없으면 sprint는 null이다.")
    @GetMapping("/boards/{boardId}/my-work")
    public ApiResponse<MyWorkResponse> myWork(@PathVariable long boardId) {
        return ApiResponse.success(myWorkService.myWork(currentUserResolver.currentUserId(), boardId));
    }

    @Operation(summary = "선택 이슈 상세와 선행 작업",
            description = "Jira Issue Link 기반 선행 작업과 blocked/waiting/ready 상태를 함께 반환한다(읽기 전용).")
    @GetMapping("/issues/{issueKey}/detail")
    public ApiResponse<JiraIssueDetailResponse> detail(@PathVariable String issueKey) {
        return ApiResponse.success(issueDetailService.detail(currentUserResolver.currentUserId(), issueKey));
    }

    /**
     * 경로에 boardId가 있는 이유는 성공 후 해당 보드의 내 작업 캐시를 정확히 비우기 위해서다.
     * 이슈 키만으로는 어느 보드의 캐시를 지울지 알 수 없다.
     */
    @Operation(summary = "칸반 상태 변경 (카드 드래그)",
            description = "목표 카테고리로 가는 Jira 전이를 찾아 적용한다. 전이가 없으면 409를 반환한다.")
    @PostMapping("/boards/{boardId}/issues/{issueKey}/transition")
    public ApiResponse<MyWorkIssueResponse> transition(
            @PathVariable long boardId,
            @PathVariable String issueKey,
            @Valid @RequestBody TransitionRequest request
    ) {
        return ApiResponse.success(transitionService.moveToCategory(
                currentUserResolver.currentUserId(), boardId, issueKey, request.targetStatusCategory()));
    }
}
