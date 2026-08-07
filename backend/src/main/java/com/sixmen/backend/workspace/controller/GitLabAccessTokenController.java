package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabAccessTokenService;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenResponse;
import com.sixmen.backend.integration.gitlab.service.dto.GitLabAccessTokenRotateResponse;
import com.sixmen.backend.workspace.controller.api.GitLabAccessTokenApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/access-token")
public class GitLabAccessTokenController implements GitLabAccessTokenApi {

    private final GitLabAccessTokenService service;

    @Override
    @GetMapping
    public ApiResponse<GitLabAccessTokenResponse> getStatus(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.getStatus(userId, workspaceId));
    }

    @Override
    @PostMapping("/rotate")
    public ApiResponse<GitLabAccessTokenRotateResponse> rotate(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.rotate(userId, workspaceId));
    }
}
