package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabMyWorkViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMyWorkResponse;
import com.sixmen.backend.workspace.controller.api.GitLabMyWorkViewApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 화면용 집계 조회. `views/` 한 단계로 원본 조회와 성격을 구분한다 — 경로만 보고 "조립된 화면 계약"인지
 * "GitLab 원본"인지 알 수 있다.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/views")
public class GitLabMyWorkViewController implements GitLabMyWorkViewApi {

    private final GitLabMyWorkViewService service;

    /**
     * Returns open merge requests the caller is involved in, classified by reason.
     */
    @Override
    @GetMapping("/my-work")
    public ApiResponse<GitLabMyWorkResponse> myWork(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.myWork(userId, workspaceId));
    }
}
