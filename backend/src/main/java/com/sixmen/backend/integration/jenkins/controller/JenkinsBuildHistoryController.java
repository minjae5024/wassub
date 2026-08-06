package com.sixmen.backend.integration.jenkins.controller;

import com.sixmen.backend.ai.buildlog.dto.BuildLogAnalysisResponse;
import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildDetailResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsBuildHistoryResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsJobStatusResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsLogSnippetResponse;
import com.sixmen.backend.integration.jenkins.service.JenkinsAnalysisService;
import com.sixmen.backend.integration.jenkins.service.JenkinsBuildHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
    private final JenkinsAnalysisService analysisService;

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
                    + "null이 정상 값이다. aiAnalysis는 AI 로그 분석의 상태와 결과이며 "
                    + "아직 아무도 분석을 요청하지 않은 빌드에서는 null이다. "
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

    @Operation(summary = "AI에 보낼 로그 미리보기",
            description = "AI에 전송될 콘솔 로그를 그대로 준다. 기본은 전문이며(mode=FULL) 수백 줄이 "
                    + "될 수 있다. **이 호출은 아무것도 전송하지 않는다** — 사용자가 이 본문을 "
                    + "확인하고 동의한 뒤 분석 요청으로 넘어간다. 전문이 상한을 넘으면 에러 지점 "
                    + "기준으로 좁혀 주고(mode=ANCHORED), 에러 지점을 못 찾으면 꼬리 60줄이라 "
                    + "원인이 안 담겼을 수 있다(mode=TAIL). 우리가 실명·비밀값을 지워 주지는 "
                    + "않으므로 화면은 이 본문을 그대로 보여줘야 한다. "
                    + "job이나 빌드 번호가 없으면 404, 연동이 없으면 404다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/builds/{buildNumber}/log-snippet")
    public ApiResponse<JenkinsLogSnippetResponse> logSnippet(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable int buildNumber,
            @RequestParam String jobName
    ) {
        return ApiResponse.success(
                analysisService.preview(userId, workspaceId, jobName, buildNumber));
    }

    @Operation(summary = "빌드 로그 AI 분석 요청",
            description = "미리보기로 확인한 로그를 AI 서버에 보내 원인 분석 작업을 만든다. "
                    + "응답의 status가 SUBMITTED면 접수된 것이고, 결과는 나중에 "
                    + "jenkins.analysis.completed SSE로 알린 뒤 빌드 상세의 aiAnalysis로 읽는다. "
                    + "같은 빌드에 진행 중이거나 이미 결과가 있는 작업이 있으면 새로 만들지 않고 "
                    + "그것을 그대로 돌려준다(버튼 연타 방어). "
                    + "실패·불안정 빌드가 아니거나 분석할 로그가 없으면 400, "
                    + "job이나 빌드 번호가 없으면 404, 연동이 없으면 404다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @PostMapping("/builds/{buildNumber}/analysis")
    public ApiResponse<BuildLogAnalysisResponse> requestAnalysis(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @PathVariable int buildNumber,
            @RequestParam String jobName
    ) {
        return ApiResponse.success(
                analysisService.request(userId, workspaceId, jobName, buildNumber));
    }
}
