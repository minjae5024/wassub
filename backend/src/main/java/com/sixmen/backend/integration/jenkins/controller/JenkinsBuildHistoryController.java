package com.sixmen.backend.integration.jenkins.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildHistoryResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse;
import com.sixmen.backend.integration.jenkins.service.JenkinsBuildHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대시보드에서 Jenkins 빌드 이력과 상세를 본다.
 *
 * <p>헤더 드롭다운의 3단을 그대로 따른다 — 주입된 job 목록 → job의 최근 빌드 → 빌드 상세.
 * 목록과 상세를 나눈 이유는 데이터 묶음이 다르기 때문이다. job 호버는 자주 일어나므로 가볍고,
 * 빌드 클릭은 사용자가 하나를 고른 것이므로 무거워도 된다.
 *
 * <p>job fullName을 경로 변수로 두지 않는 이유는 {@code /}가 들어 있어서다
 * ({@link JenkinsBuildController}와 같다). 빌드 번호는 정수라 경로 변수로 안전하다.
 */
@Tag(name = "Jenkins 빌드 이력")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/jenkins/jobs")
@RequiredArgsConstructor
public class JenkinsBuildHistoryController {

    private final JenkinsBuildHistoryService buildHistoryService;

    @Operation(summary = "주입된 job의 최근 빌드 결과 목록",
            description = "웹훅을 주입한 job과 각 job의 최근 빌드 결과를 준다. 드롭다운이 job마다 "
                    + "성공·실패를 칠하는 데 쓴다. status는 SUCCESS / FAILURE(UNSTABLE·ABORTED 포함) / "
                    + "NONE(한 번도 빌드하지 않았거나 판정할 수 없음) 셋이다. "
                    + "Jenkins를 호출하지 않으므로 Jenkins가 죽어 있어도 응답한다. "
                    + "Jenkins에서 직접 삭제한 job은 주입을 해제할 때까지 목록에 남는다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/statuses")
    public ApiResponse<JenkinsJobStatusResponse> jobStatuses(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(buildHistoryService.jobStatuses(userId, workspaceId));
    }

    @Operation(summary = "job의 최근 빌드 이력",
            description = "최신순으로 5건을 준다. 개수는 고정이다. 진행 중인 빌드도 포함되며 "
                    + "그때 result는 null이고 building이 true다. commitAuthor는 커밋 작성자이며 "
                    + "유발자가 아니다 — Jenkins REST는 유발자를 주지 않는다. "
                    + "없는 job은 404, 연동이 없으면 404다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/builds")
    public ApiResponse<JenkinsBuildHistoryResponse> recentBuilds(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @RequestParam String jobName
    ) {
        return ApiResponse.success(buildHistoryService.recentBuilds(userId, workspaceId, jobName));
    }

    @Operation(summary = "빌드 상세",
            description = "빌드 한 건의 상세를 준다. MR로 인한 빌드면 sourceBranch·targetBranch가, "
                    + "푸시로 인한 빌드면 targetBranch만 채워진다. 커밋 정보는 빌드에 따라 없을 수 있어 "
                    + "null이 정상 값이다. AI 요약은 아직 담지 않는다. "
                    + "job이나 빌드 번호가 없으면 404, 연동이 없으면 404다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/builds/{buildNumber}")
    public ApiResponse<JenkinsBuildDetailResponse> buildDetail(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable int buildNumber,
            @RequestParam String jobName
    ) {
        return ApiResponse.success(
                buildHistoryService.buildDetail(userId, workspaceId, jobName, buildNumber));
    }
}
