package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabTeamFlowViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabTeamFlowResponse;
import com.sixmen.backend.workspace.controller.api.GitLabTeamFlowViewApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 화면용 집계 조회. 팀 리뷰 흐름은 호출자 신원과 무관한 팀 전체 지표라 개인 지표(`views/my-work`)와
 * 엔드포인트를 나눈다 — 한 엔드포인트가 GitLab 호출 하나에 대응해 같은 데이터를 두 번 부르지 않는다.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/views")
public class GitLabTeamFlowViewController implements GitLabTeamFlowViewApi {

    private final GitLabTeamFlowViewService service;

    /**
     * Returns the status distribution of all open merge requests.
     */
    @Override
    @GetMapping("/merge-requests")
    public ApiResponse<GitLabTeamFlowResponse> teamFlow(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.teamFlow(userId, workspaceId));
    }
}
