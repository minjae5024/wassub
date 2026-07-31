package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabActivityViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabActivityResponse;
import com.sixmen.backend.workspace.controller.api.GitLabActivityViewApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 화면용 집계 조회. 활동과 팀원을 한 엔드포인트에 담는다 — 멤버별 활동량이 이벤트 표본을 필요로 하고
 * 봇 판정을 두 블록이 공유하므로, 나누면 이벤트를 두 번 부르게 된다.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/views")
public class GitLabActivityViewController implements GitLabActivityViewApi {

    private final GitLabActivityViewService service;

    /**
     * Returns the activity trend and the bot-filtered member list.
     */
    @Override
    @GetMapping("/activity")
    public ApiResponse<GitLabActivityResponse> activity(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.activity(userId, workspaceId));
    }
}
