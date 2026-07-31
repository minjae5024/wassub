package com.sixmen.backend.integration.jenkins.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectRequest;
import com.sixmen.backend.integration.jenkins.dto.JenkinsConnectionResponse;
import com.sixmen.backend.integration.jenkins.service.JenkinsConnectionService;
import com.sixmen.backend.integration.jenkins.service.JenkinsWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jenkins 연동 관리 및 Webhook 수신.
 *
 * <p>경로를 workspace 하위에 두는 이유: Jenkins는 팀 공유 CI/CD 도구이므로 사용자 단위가 아닌
 * 워크스페이스 단위 연동이 적합하다.
 */
@Tag(name = "Jenkins 연동")
@RestController
@RequestMapping("/api/workspaces/{workspaceId}/jenkins")
@RequiredArgsConstructor
public class JenkinsConnectionController {

    private final JenkinsConnectionService connectionService;
    private final JenkinsWebhookService webhookService;

    /**
     * 우리 서버의 외부 접근 가능 base URL. Webhook URL 조립에 사용한다.
     *
     * <p>프론트엔드 주소가 아니라 <b>Jenkins가 호출할 수 있는 우리 서버 주소</b>다.
     * Jira 웹훅의 {@code public-base-url}과 같은 목적이며 localhost는 쓸 수 없다.
     */
    @Value("${app.integration.jenkins.webhook.public-base-url:}")
    private String webhookPublicBaseUrl;

    @Operation(summary = "Jenkins 연동 등록",
            description = "Jenkins URL, username, API Key를 검증하고 Notification 플러그인을 설치한다. "
                    + "Admin 권한 API Key가 필요하며, 워크스페이스 OWNER만 호출할 수 있다.")
    @PostMapping("/connect")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<JenkinsConnectionResponse> connect(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId,
            @Valid @RequestBody JenkinsConnectRequest request
    ) {
        JenkinsConnectionResponse response =
                connectionService.connect(userId, workspaceId, request, webhookPublicBaseUrl);
        return ApiResponse.success(201, "Jenkins 연동이 완료되었습니다.", response);
    }

    @Operation(summary = "Jenkins 연동 상태 조회",
            description = "연동 여부와 플러그인 설치 상태를 반환한다. PENDING_PLUGIN 상태이면 플러그인 설치 완료 여부를 재확인한다. "
                    + "워크스페이스 멤버 전원이 호출할 수 있다.")
    @GetMapping("/connection")
    public ApiResponse<JenkinsConnectionResponse> getConnection(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        return ApiResponse.success(connectionService.getConnection(userId, workspaceId));
    }

    @Operation(summary = "Jenkins 연동 해제",
            description = "DB에서 연동 정보를 삭제한다. Jenkins 쪽 Credential은 직접 삭제해야 한다. "
                    + "워크스페이스 OWNER만 호출할 수 있다.")
    @DeleteMapping("/connect")
    public ApiResponse<Void> disconnect(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long workspaceId
    ) {
        connectionService.disconnect(userId, workspaceId);
        return ApiResponse.empty();
    }

    /**
     * Jenkins Notification 플러그인에서 보내는 빌드 이벤트를 수신한다.
     *
     * <p><b>경로 주의</b>: 이 경로는 {@code SecurityConfig}에서 POST만 열려 있다.
     * 발신자 검증은 경로 마지막 세그먼트의 토큰으로 한다 — Notification 플러그인은 커스텀
     * Authorization 헤더를 보낼 수 없다(ADR-0010). Jira 웹훅과 같은 방식이다.
     */
    @Operation(summary = "Jenkins 빌드 이벤트 수신 (Jenkins → 우리 서버)",
            description = "Jenkins Notification 플러그인이 빌드 완료 시 호출한다. "
                    + "경로의 webhookSecret으로 발신자를 검증하며, 이 URL은 Jenkins Credential에 저장돼 있다.")
    @PostMapping("/webhook/{webhookSecret}")
    public ApiResponse<Void> receiveWebhook(
            @PathVariable Long workspaceId,
            @PathVariable String webhookSecret,
            @RequestBody(required = false) String payload
    ) {
        webhookService.receive(workspaceId, webhookSecret, payload);
        return ApiResponse.empty();
    }
}
