package com.sixmen.backend.integration.jenkins.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobParametersResponse;
import com.sixmen.backend.integration.jenkins.service.JenkinsBuildTriggerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대시보드에서 Jenkins job을 직접 빌드한다.
 *
 * <p>웹훅 주입은 {@link JenkinsJobController}가 다룬다 — 경로는 같은 {@code /jenkins/jobs} 아래지만
 * 주입은 job <b>설정</b>을 바꾸는 OWNER 전용 작업이고 빌드는 멤버 전원이 쓰는 일상 동작이라
 * 권한도 대상도 다르다.
 *
 * <p>job fullName을 경로 변수로 두지 않는 이유는 {@link JenkinsBuildRequest} 참조.
 */
@Tag(name = "Jenkins 수동 빌드")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/jenkins/jobs")
@RequiredArgsConstructor
public class JenkinsBuildController {

    private final JenkinsBuildTriggerService buildTriggerService;

    @Operation(summary = "job 파라미터 정의 조회",
            description = "빌드 전에 입력 폼이 필요한지, 어떤 입력이 필요한지 확인한다. "
                    + "parameters가 비어 있으면 파라미터 없는 job이다. "
                    + "type이 PASSWORD인 파라미터가 있으면 그 job은 수동 빌드가 막혀 있다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/parameters")
    public ApiResponse<JenkinsJobParametersResponse> parameters(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @RequestParam String jobName
    ) {
        return ApiResponse.success(buildTriggerService.parameters(userId, workspaceId, jobName));
    }

    @Operation(summary = "job 수동 빌드",
            description = "빌드를 Jenkins 큐에 넣는다. 빌드 번호는 큐에서 실행으로 넘어가야 정해지므로 "
                    + "응답에 담지 않으며, 완료는 cicd.build SSE로 알린다. "
                    + "비밀 파라미터가 있는 job은 400, 선택지 밖의 값은 400, "
                    + "비활성 job은 409, 없는 job은 404다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @PostMapping("/build")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Void> build(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody JenkinsBuildRequest request
    ) {
        buildTriggerService.build(userId, workspaceId, request);
        return ApiResponse.success(202, "빌드를 요청했습니다.", null);
    }
}
