package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabMergeRequestReviewViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabMergeRequestReviewResponse;
import com.sixmen.backend.workspace.controller.api.GitLabMergeRequestReviewViewApi;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/views")
public class GitLabMergeRequestReviewViewController implements GitLabMergeRequestReviewViewApi {

    private final GitLabMergeRequestReviewViewService service;

    /**
     * Returns review comments and CI statuses for the given merge request.
     */
    @Override
    @GetMapping("/merge-requests/{iid}")
    public ApiResponse<GitLabMergeRequestReviewResponse> review(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @PathVariable @Min(1) long iid,
            @RequestParam @NotBlank String sha
    ) {
        return ApiResponse.success(service.review(userId, workspaceId, iid, sha));
    }
}
