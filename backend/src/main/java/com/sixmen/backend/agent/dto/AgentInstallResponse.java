package com.sixmen.backend.agent.dto;

import com.sixmen.backend.agent.domain.AgentStatus;
import java.time.Instant;

/**
 * 설치 화면에 필요한 모든 것.
 *
 * <p>명령어 문자열을 서버가 완성해서 내려준다. 프론트가 base URL과 토큰을 조립하면
 * 서버 주소가 두 곳에서 관리되므로, 조립은 서버에서만 한다.
 */
public record AgentInstallResponse(
        String installCommand,
        String uninstallCommand,
        String token,
        AgentStatus status,
        Instant lastSeenAt
) {
}
