package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.dto.JiraConnectionResponse;
import com.sixmen.backend.integration.jira.dto.JiraFailedWebhookResponse;
import com.sixmen.backend.integration.jira.entity.JiraWorkspaceConnection;
import com.sixmen.backend.integration.jira.entity.WebhookStatus;
import com.sixmen.backend.integration.jira.repository.JiraWorkspaceConnectionRepository;
import com.sixmen.backend.workspace.domain.WorkspaceMember;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jira 연동 상태 조회. 연동은 팀(workspace) 단위이므로 요청자의 workspace 연결을 본다.
 */
@Service
@RequiredArgsConstructor
public class JiraConnectionService {

    /** 사용자에게 "재연동이 필요하다"고 알려야 하는 웹훅 상태. */
    private static final Set<WebhookStatus> FAILED_STATUSES =
            Set.of(WebhookStatus.FAILED, WebhookStatus.EXPIRED);

    private final WorkspaceMemberRepository memberRepository;
    private final JiraWorkspaceConnectionRepository connectionRepository;

    @Transactional(readOnly = true)
    public JiraConnectionResponse findConnection(Long userId) {
        Long workspaceId = resolveWorkspaceId(userId);
        if (workspaceId == null) {
            return JiraConnectionResponse.disconnected();
        }
        return connectionRepository.findByWorkspaceId(workspaceId)
                .map(connection -> new JiraConnectionResponse(
                        true, connection.getCreatedAt(), connection.getSiteUrl()))
                .orElseGet(JiraConnectionResponse::disconnected);
    }

    /** 요청자의 workspace. 사용자 ∈ 1 workspace 전제. 소속이 없으면 null(미연동으로 응답). */
    private Long resolveWorkspaceId(Long userId) {
        List<WorkspaceMember> members = memberRepository.findAllByUserId(userId);
        return members.isEmpty() ? null : members.getFirst().getWorkspaceId();
    }

    /**
     * <b>본인</b> 연동의 웹훅이 실패·만료 상태인지 조회한다. 정상이면 빈 목록이다.
     *
     * <p><b>상태만으로 전체를 조회하지 않는다.</b> 예전에는 {@code findByWebhookStatusIn}으로
     * 모든 사용자의 ownerId·siteUrl을 반환했고, 이 엔드포인트가 공개 경로에 있어 그대로
     * 노출됐다. 운영 전체를 조망해야 한다면 관리자 인가를 갖춘 별도 엔드포인트로 분리한다.
     *
     * <p>workspace당 Jira 연동은 1건이라 결과는 0 또는 1건이지만, 응답 형태를 바꾸지 않으려고
     * 목록으로 유지한다.
     */
    @Transactional(readOnly = true)
    public List<JiraFailedWebhookResponse> findFailedWebhooks(Long userId) {
        Long workspaceId = resolveWorkspaceId(userId);
        if (workspaceId == null) {
            return List.of();
        }
        JiraWorkspaceConnection connection = connectionRepository.findByWorkspaceId(workspaceId).orElse(null);
        if (connection == null || connection.getWebhookStatus() == null
                || !FAILED_STATUSES.contains(connection.getWebhookStatus())) {
            return List.of();
        }
        return List.of(new JiraFailedWebhookResponse(
                connection.getSiteUrl(),
                connection.getWebhookId(),
                connection.getWebhookExpiresAt(),
                connection.getWebhookStatus()));
    }
}
