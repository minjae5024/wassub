package com.sixmen.backend.integration.jira.controller;

import com.sixmen.backend.global.response.ApiResponse;
import com.sixmen.backend.global.security.CurrentUserResolver;
import com.sixmen.backend.integration.jira.dto.JiraConnectionResponse;
import com.sixmen.backend.integration.jira.dto.JiraFailedWebhookResponse;
import com.sixmen.backend.integration.jira.service.JiraConnectionDisconnectService;
import com.sixmen.backend.integration.jira.service.JiraConnectionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Jira 연동 상태 및 웹훅 상태 조회.
 *
 * <p>{@code /auth/me}가 아니라 이 경로에 둔 이유: 연동 상태는 provider별 관심사이므로
 * {@code /api/{provider}/**} 네임스페이스 아래 두어야 GitLab·Notion이 추가돼도 경로가 충돌하지
 * 않는다.
 */
@Tag(name = "Jira 연동")
@RestController
@RequestMapping("/api/jira")
@RequiredArgsConstructor
public class JiraConnectionController {

    private final JiraConnectionService connectionService;
    private final JiraConnectionDisconnectService disconnectService;
    private final CurrentUserResolver currentUserResolver;

    @Operation(summary = "Jira 연동 상태 조회", description = "대시보드 진입 전에 호출해 연동 버튼 노출 여부를 판단한다.")
    @GetMapping("/connection")
    public ApiResponse<JiraConnectionResponse> connection() {
        Long userId = currentUserResolver.currentUserId();
        return ApiResponse.success(connectionService.findConnection(userId));
    }

    /**
     * <b>경로 주의</b>: {@code /api/jira/webhooks/**} 아래에 두면 안 된다. 그 경로는 Jira가 인증
     * 없이 호출하는 수신 전용 네임스페이스라 {@code SecurityConfig}에서 열려 있고, 실제로 이
     * 엔드포인트가 거기 있던 동안 <b>인증 없이 전체 사용자의 연동 정보가 노출됐다.</b>
     */
    @Operation(summary = "내 Jira 웹훅 실패/만료 상태 조회",
            description = "본인 연동의 웹훅 등록·갱신이 실패했는지 점검한다. 정상이면 빈 목록이다.")
    @GetMapping("/connection/webhooks/failed")
    public ApiResponse<List<JiraFailedWebhookResponse>> failedWebhooks() {
        Long userId = currentUserResolver.currentUserId();
        return ApiResponse.success(connectionService.findFailedWebhooks(userId));
    }

    @Operation(summary = "Jira 연동 해제",
            description = "팀(workspace)의 Jira 연결을 삭제한다. OWNER만 가능하며, 이미 해제된 상태여도 204다(멱등).")
    @DeleteMapping("/connection")
    public ResponseEntity<Void> disconnect() {
        disconnectService.disconnect(currentUserResolver.currentUserId());
        return ResponseEntity.noContent().build();
    }
}
