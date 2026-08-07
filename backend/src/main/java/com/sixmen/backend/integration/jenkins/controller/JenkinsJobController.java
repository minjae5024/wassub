package com.sixmen.backend.integration.jenkins.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobActionResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobInjectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobListResponse;
import com.sixmen.backend.integration.jenkins.service.JenkinsJobInjectionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jenkins job별 웹훅 엔드포인트 주입 관리.
 *
 * <p>연동 등록·해제는 {@link JenkinsConnectionController}가 다룬다. job은 연동 이후에도
 * 추가·삭제되므로 주입은 언제든 다시 호출할 수 있는 별개 엔드포인트다(ADR-0010 결정 6).
 *
 * <p>제거를 {@code DELETE}가 아닌 {@code POST}로 두는 이유는 ADR-0011 결과 참조 — 대상 목록을
 * 본문으로 받아야 하는데 {@code DELETE} 본문은 클라이언트·프록시 구현에 따라 유실될 수 있다.
 * 기존 연동 API도 {@code /connect} 형태의 동작 경로를 쓰고 있어 형태도 어긋나지 않는다.
 */
@Tag(name = "Jenkins 웹훅 주입")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/jenkins/jobs")
@RequiredArgsConstructor
public class JenkinsJobController {

    private final JenkinsJobInjectionService injectionService;

    @Operation(summary = "Jenkins job 목록 및 주입 현황 조회",
            description = "주입 대상이 될 수 있는 job과, JobProperty를 붙일 수 없어 대상이 아닌 컨테이너 "
                    + "아이템(Folder/Multibranch/Organization Folder)을 함께 반환한다. "
                    + "job의 injected는 Jenkins 실제 설정, recorded는 우리 DB 기록이며 둘이 다르면 "
                    + "누군가 Jenkins에서 직접 바꾼 것이다. 워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping
    public ApiResponse<JenkinsJobListResponse> listJobs(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(injectionService.listJobs(userId, workspaceId));
    }

    @Operation(summary = "빌드 완료 웹훅 주입",
            description = "all=true면 주입 가능한 job 전체, jobNames를 주면 해당 job만 주입한다(둘 중 하나만). "
                    + "이미 주입된 job은 건너뛰며, job 하나가 실패해도 나머지는 처리한다. "
                    + "결과는 job별 outcome으로 반환한다. 워크스페이스 OWNER만 호출할 수 있다.")
    @PostMapping("/inject")
    public ApiResponse<JenkinsJobActionResponse> inject(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody JenkinsJobInjectRequest request
    ) {
        return ApiResponse.success(injectionService.inject(userId, workspaceId, request));
    }

    @Operation(summary = "주입한 웹훅 제거",
            description = "우리가 심은 엔드포인트만 제거하고 팀이 직접 설정한 다른 알림은 남긴다. "
                    + "all=true면 우리가 심은 것 전부(DB 기록 + Jenkins에 실제로 남아 있는 것)를 대상으로 한다. "
                    + "워크스페이스 OWNER만 호출할 수 있다.")
    @PostMapping("/remove")
    public ApiResponse<JenkinsJobActionResponse> remove(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody JenkinsJobInjectRequest request
    ) {
        return ApiResponse.success(injectionService.remove(userId, workspaceId, request));
    }
}
