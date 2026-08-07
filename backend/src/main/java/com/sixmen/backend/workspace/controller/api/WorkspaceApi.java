package com.sixmen.backend.workspace.controller.api;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.workspace.dto.CreateWorkspaceRequest;
import com.sixmen.backend.workspace.dto.JoinWorkspaceResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse;
import com.sixmen.backend.workspace.dto.WorkspaceAccessResponse.WorkspaceSummary;
import com.sixmen.backend.workspace.dto.WorkspaceResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "Workspace", description = "워크스페이스 생성/참여 API")
public interface WorkspaceApi {
    @Operation(summary = "GitLab 프로젝트 기반 워크스페이스 생성", description = "setup ticket으로 GitLab 프로젝트·Maintainer 권한을 재검증하고, "
            + "요청자를 OWNER로 하는 워크스페이스와 GitLab 프로젝트 연결, GitLab 멤버 전원의 참여 후보를 하나의 트랜잭션으로 저장한다. "
            + "이미 다른 워크스페이스에 연결된 GitLab 프로젝트는 409를 반환한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "생성 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = WorkspaceResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "이미 다른 워크스페이스에 연결된 GitLab 프로젝트", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<WorkspaceResponse> create(@AuthenticationPrincipal Long userId,
                                         @Valid CreateWorkspaceRequest request);

    @Operation(summary = "워크스페이스 참여", description = "요청자의 GitLab 외부 ID가 해당 워크스페이스의 참여 후보와 일치할 때만 MEMBER로 참여시킨다. "
            + "GitLab 계정이 없거나 후보가 아니면 403, 이미 참여했거나 워크스페이스가 종료됐으면 409를 반환한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "참여 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = JoinWorkspaceResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "참여 후보가 아님", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "이미 참여했거나 종료된 워크스페이스", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<JoinWorkspaceResponse> join(@AuthenticationPrincipal Long userId,
                                            @PathVariable Long workspaceId);

    @Operation(summary = "로그인 사용자의 워크스페이스 접근 상태 조회", description = "실제 참여 중인 워크스페이스가 있으면 JOINED, GitLab 계정과 일치하는 "
            + "참여 후보가 있으면 JOIN_AVAILABLE, GitLab 계정은 있으나 후보가 없으면 PROJECT_OWNER_CONNECTION_PENDING, "
            + "GitLab 계정이 없으면 NO_GITLAB_PROJECT를 반환한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = WorkspaceAccessResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<WorkspaceAccessResponse> access(@AuthenticationPrincipal Long userId);

    @Operation(summary = "참여 중인 워크스페이스 목록 조회", description = "요청자가 실제로 참여 중인 워크스페이스만 역할 및 종료 여부와 함께 반환한다. "
            + "참여 후보는 포함하지 않으므로 워크스페이스 전환 화면에 사용한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공", content = @Content(mediaType = "application/json", schema = @Schema(implementation = WorkspaceSummary.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<List<WorkspaceSummary>> list(@AuthenticationPrincipal Long userId);

    @Operation(summary = "워크스페이스 삭제", description = "OWNER만 호출할 수 있다. GitLab 웹훅과 Project Access Token을 먼저 회수한 뒤 "
            + "워크스페이스·멤버십·참여 후보·연동 정보(암호화된 PAT 포함)와 도구 연동 데이터(Jira·Jenkins·Notion의 "
            + "암호화 토큰·시크릿·스냅샷)를 모두 삭제한다. Jira 웹훅 해지·Notion 토큰 revoke 등 도구 외부 자원 회수는 "
            + "best-effort이며 실패해도 삭제를 진행한다. GitLab 자원 정리가 실패하면 삭제를 중단하고 502를 반환한다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "삭제 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authorization Bearer AT가 없거나 유효하지 않은 요청", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "OWNER가 아님", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "워크스페이스를 찾을 수 없음", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "GitLab 자원 정리 실패 — 재시도 필요", content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))})
    @SecurityRequirement(name = "bearerAuth")
    ApiResponse<Void> delete(@AuthenticationPrincipal Long userId, @PathVariable Long workspaceId);
}
