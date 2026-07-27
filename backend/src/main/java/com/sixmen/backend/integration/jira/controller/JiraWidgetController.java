package com.sixmen.backend.integration.jira.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.integration.jira.dto.ActivityItem;
import com.sixmen.backend.integration.jira.dto.BoardResponse;
import com.sixmen.backend.integration.jira.dto.DueItem;
import com.sixmen.backend.integration.jira.dto.SprintDashboardResponse;
import com.sixmen.backend.integration.jira.service.JiraWidgetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jira 위젯 조회 API.
 *
 * <p>엔드포인트는 서로 독립적이다 — 하나가 실패해도 나머지 응답에는 영향이 없다. 프론트는 세
 * 엔드포인트를 <b>동시에</b> 호출한다.
 *
 * <p>미연동 상태에서 호출하면 {@code 404 "Jira 연동이 필요합니다."}로 응답한다.
 */
@Tag(name = "Jira 위젯")
@RestController
@RequestMapping("/api/jira")
@RequiredArgsConstructor
public class JiraWidgetController {

    private final JiraWidgetService widgetService;
    private final CurrentUserResolver currentUserResolver;

    @Operation(summary = "보드 목록", description = "이후 위젯 요청에 넘길 boardId를 여기서 얻는다.")
    @GetMapping("/boards")
    public ApiResponse<List<BoardResponse>> boards() {
        return ApiResponse.success(widgetService.boards(currentUserResolver.currentUserId()));
    }

    @Operation(summary = "스프린트 대시보드 (W1·W2·W3)",
            description = "한 번의 호출로 요약·칸반·팀원별 작업량을 함께 반환한다. 나눠 호출하지 말 것.")
    @GetMapping("/boards/{boardId}/sprint-dashboard")
    public ApiResponse<SprintDashboardResponse> sprintDashboard(@PathVariable long boardId) {
        return ApiResponse.success(
                widgetService.sprintDashboard(currentUserResolver.currentUserId(), boardId));
    }

    @Operation(summary = "최근 활동 (W4)", description = "보드 전체 이슈를 업데이트 최신순 8건 반환한다.")
    @GetMapping("/boards/{boardId}/activities")
    public ApiResponse<List<ActivityItem>> activities(@PathVariable long boardId) {
        return ApiResponse.success(
                widgetService.activities(currentUserResolver.currentUserId(), boardId));
    }

    @Operation(summary = "기한 관리 (W5)", description = "마감일이 있는 미완료 이슈를 임박순 최대 10건 반환한다.")
    @GetMapping("/boards/{boardId}/due-issues")
    public ApiResponse<List<DueItem>> dueIssues(@PathVariable long boardId) {
        return ApiResponse.success(
                widgetService.dueIssues(currentUserResolver.currentUserId(), boardId));
    }
}
