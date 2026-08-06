package com.sixmen.backend.agent.controller;

import com.sixmen.backend.agent.domain.MetricRange;
import com.sixmen.backend.agent.dto.AgentInstallResponse;
import com.sixmen.backend.agent.dto.AgentMetricsResponse;
import com.sixmen.backend.agent.service.AgentMetricQueryService;
import com.sixmen.backend.agent.service.AgentTokenService;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.workspace.service.WorkspaceAuthorizationService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 프론트가 JWT로 호출하는 에이전트 관리·조회 API. */
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/workspaces/{workspaceId}/agent")
public class WorkspaceAgentController {

    private final AgentTokenService tokenService;
    private final AgentMetricQueryService queryService;
    private final WorkspaceAuthorizationService authorizationService;

    @Operation(summary = "에이전트 설치 정보 조회",
            description = "설치/삭제 명령어와 토큰, 현재 연결 상태를 반환한다. "
                    + "토큰이 없으면 생성하고 있으면 그대로 반환한다(멱등) — "
                    + "재조회로 토큰이 바뀌면 이미 설치된 에이전트가 인증에 실패한다.")
    @GetMapping("/install")
    public ApiResponse<AgentInstallResponse> install(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        authorizationService.requireMember(userId, workspaceId);
        return ApiResponse.success(tokenService.installInfo(workspaceId));
    }

    @Operation(summary = "에이전트 토큰 재발급",
            description = "새 토큰을 발급한다. 기존 토큰으로 전송하던 에이전트는 "
                    + "인증에 실패하므로 재설치가 필요하다.")
    @PostMapping("/token/regenerate")
    public ApiResponse<AgentInstallResponse> regenerate(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId
    ) {
        authorizationService.requireOwner(userId, workspaceId);
        return ApiResponse.success(tokenService.regenerate(workspaceId));
    }

    @Operation(summary = "메트릭 시계열 조회",
            description = "range(30m, 1h, 24h) 구간을 버킷 평균으로 집계해 반환한다. "
                    + "네트워크는 누적값이 아니라 초당 바이트로 환산된 값이다.")
    @GetMapping("/metrics")
    public ApiResponse<AgentMetricsResponse> metrics(
            @AuthenticationPrincipal Long userId,
            @PathVariable @Min(1) Long workspaceId,
            @RequestParam(defaultValue = "1h") String range
    ) {
        authorizationService.requireMember(userId, workspaceId);
        return ApiResponse.success(queryService.metrics(workspaceId, parseRange(range)));
    }

    private MetricRange parseRange(String range) {
        try {
            return MetricRange.from(range);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
