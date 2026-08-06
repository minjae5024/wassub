package com.sixmen.backend.agent.service;

import com.sixmen.backend.agent.domain.AgentStatus;
import com.sixmen.backend.agent.dto.AgentInstallResponse;
import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.workspace.domain.Workspace;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 에이전트 토큰 발급과 설치 명령어 조립을 담당한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentTokenService {

    private static final String TOKEN_PREFIX = "wsk_";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final WorkspaceRepository workspaceRepository;

    @Value("${app.agent.public-base-url}")
    private String publicBaseUrl;

    @Value("${app.agent.default-health-url:}")
    private String defaultHealthUrl;

    /**
     * 설치 정보를 반환한다. 토큰이 없으면 만들고, 있으면 그대로 쓴다(멱등).
     *
     * <p>조회할 때마다 재발급하면 설치 화면을 새로고침하는 것만으로 이미 돌고 있는
     * 에이전트가 401이 된다. 재발급은 {@link #regenerate} 로만 한다.
     */
    @Transactional
    public AgentInstallResponse installInfo(Long workspaceId) {
        Workspace workspace = requireWorkspace(workspaceId);
        if (workspace.getAgentToken() == null) {
            workspace.issueAgentToken(generateToken());
        }
        return toResponse(workspace);
    }

    @Transactional
    public AgentInstallResponse regenerate(Long workspaceId) {
        Workspace workspace = requireWorkspace(workspaceId);
        workspace.issueAgentToken(generateToken());
        return toResponse(workspace);
    }

    private Workspace requireWorkspace(Long workspaceId) {
        return workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "Workspace를 찾을 수 없습니다."));
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private AgentInstallResponse toResponse(Workspace workspace) {
        String base = publicBaseUrl.replace("\"", "").replaceAll("/+$", "");
        StringBuilder install = new StringBuilder()
                .append("curl -sSL ").append(base).append("/api/agents/install.sh")
                .append(" | sudo bash -s -- --token=").append(workspace.getAgentToken())
                .append(" --server=").append(base);
        if (!defaultHealthUrl.isBlank()) {
            String healthUrl = defaultHealthUrl.replace("\"", "");
            install.append(" --health-url=").append(healthUrl);
        }

        String uninstall = "curl -sSL " + base + "/api/agents/install.sh"
                + " | sudo bash -s -- --uninstall";

        return new AgentInstallResponse(
                install.toString(),
                uninstall,
                workspace.getAgentToken(),
                AgentStatus.of(workspace.getAgentLastSeenAt(), Instant.now()),
                workspace.getAgentLastSeenAt()
        );
    }
}
