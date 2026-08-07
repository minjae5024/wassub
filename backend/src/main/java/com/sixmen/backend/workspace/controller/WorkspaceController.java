package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.controller.api.WorkspaceApi;
import com.sixmen.backend.workspace.dto.CreateWorkspaceRequest;
import com.sixmen.backend.workspace.dto.JoinWorkspaceResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse.WorkspaceSummary;
import com.sixmen.backend.workspace.dto.WorkspaceResponse;
import com.sixmen.backend.workspace.service.WorkspaceAccessService;
import com.sixmen.backend.workspace.service.WorkspaceDeletionService;
import com.sixmen.backend.workspace.service.WorkspaceMembershipService;
import com.sixmen.backend.workspace.service.WorkspaceSetupService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController implements WorkspaceApi {

    private final WorkspaceSetupService setupService;
    private final WorkspaceMembershipService membershipService;
    private final WorkspaceAccessService accessService;
    private final WorkspaceDeletionService deletionService;

    @Override
    @PostMapping
    public ApiResponse<WorkspaceResponse> create(@AuthenticationPrincipal Long userId,
                                                 @Valid @RequestBody CreateWorkspaceRequest request) {
        return ApiResponse.success(setupService.create(userId, request));
    }

    @Override
    @PostMapping("/{workspaceId}/join")
    public ApiResponse<JoinWorkspaceResponse> join(@AuthenticationPrincipal Long userId,
                                                   @PathVariable Long workspaceId) {
        return ApiResponse.success(membershipService.join(userId, workspaceId));
    }

    @Override
    @GetMapping("/access")
    public ApiResponse<WorkspaceAccessResponse> access(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(accessService.getAccess(userId));
    }

    @Override
    @GetMapping
    public ApiResponse<List<WorkspaceSummary>> list(@AuthenticationPrincipal Long userId) {
        return ApiResponse.success(accessService.getJoinedWorkspaces(userId));
    }

    @Override
    @DeleteMapping("/{workspaceId}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal Long userId, @PathVariable Long workspaceId) {
        deletionService.delete(userId, workspaceId);
        return ApiResponse.success(null);
    }
}
