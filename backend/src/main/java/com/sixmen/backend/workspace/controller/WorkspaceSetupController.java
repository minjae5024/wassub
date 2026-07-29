package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.api.WorkspaceSetupApi;
import com.sixmen.backend.integration.gitlab.service.GitLabProjectDiscoveryService;
import com.sixmen.backend.integration.gitlab.service.GitLabSetupAuthorizationService;
import com.sixmen.backend.integration.gitlab.service.dto.ProjectCandidateResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceSetupController implements WorkspaceSetupApi {

    private final GitLabProjectDiscoveryService discoveryService;
    private final GitLabSetupAuthorizationService setupAuthorizationService;

    @Override
    @GetMapping("/setup/projects")
    public ApiResponse<List<ProjectCandidateResponse>> projects(@AuthenticationPrincipal Long userId,
                                                                @RequestParam String ticket) {
        return ApiResponse.success(discoveryService.recommend(setupAuthorizationService.accessTokenFor(userId, ticket)));
    }
}
