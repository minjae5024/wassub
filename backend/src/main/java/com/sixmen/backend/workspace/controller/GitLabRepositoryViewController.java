package com.sixmen.backend.workspace.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.gitlab.service.GitLabRepositoryViewService;
import com.sixmen.backend.integration.gitlab.service.dto.dashboard.views.GitLabRepositoryViewResponse;
import com.sixmen.backend.workspace.controller.api.GitLabRepositoryViewApi;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 화면용 집계 조회. 저장소와 설정 점검을 한 엔드포인트에 담는다 — 설정 점검이 프로젝트·브랜치를 판정
 * 근거로 쓰므로 나누면 같은 데이터를 두 번 부른다. 이 블록들은 거의 변하지 않아 클라이언트가 캐시할 수
 * 있다는 것도 MR 흐름과 분리한 이유다.
 */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/gitlab/views")
public class GitLabRepositoryViewController implements GitLabRepositoryViewApi {

    private final GitLabRepositoryViewService service;

    /**
     * Returns repository stats and the settings health checks.
     */
    @Override
    @GetMapping("/repository")
    public ApiResponse<GitLabRepositoryViewResponse> repository(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        return ApiResponse.success(service.repository(userId, workspaceId));
    }
}
