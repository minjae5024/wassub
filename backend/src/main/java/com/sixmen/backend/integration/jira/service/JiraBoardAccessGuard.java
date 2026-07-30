package com.sixmen.backend.integration.jira.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 요청자가 그 보드를 볼 수 있는지 확인하고, 캐시 키에 쓸 workspace와 projectKey를 함께 돌려준다.
 *
 * <p><b>팀(workspace) 단위 모델</b>: 접근 자체는 workspace 소속으로 결정된다. 소속이 없으면
 * {@link JiraWorkspaceConnectionService#resolveWorkspaceId}가 미연동으로 끊는다. 팀 공유 토큰으로
 * {@code board/{id}}를 호출해 그 사이트에 실재하는 보드인지 확인하고 projectKey를 얻는다(볼 수 없는
 * 보드면 Jira가 403/404).
 *
 * <p>위젯 캐시는 이제 <b>workspace 단위로 공유</b>되므로 접근 확인 결과도 workspace 키로 캐시한다.
 * 실패는 캐시하지 않으므로(단일 비행 캐시 규칙) 권한이 생기면 즉시 반영된다.
 */
@Component
@RequiredArgsConstructor
public class JiraBoardAccessGuard {

    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);

    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;
    private final JiraWorkspaceConnectionService connectionService;
    private final JiraWebhookRegistry webhookRegistry;

    /**
     * @return 접근 컨텍스트(workspaceId + projectKey). projectKey는 프로젝트 정보가 없으면 null.
     */
    public BoardAccess assertAccessible(Long userId, long boardId) {
        long workspaceId = connectionService.resolveWorkspaceId(userId);
        // 캐시는 null을 "값 없음"과 구분하지 못하므로 빈 문자열로 저장하고 여기서 되돌린다.
        String projectKey = cache.getOrLoad(
                "jira:access:" + workspaceId + ":" + boardId, ACCESS_TTL, new TypeReference<String>() {
                },
                () -> {
                    // 볼 수 없는 보드면 여기서 403/404가 그대로 올라간다.
                    var location = apiClient.board(userId, boardId).location();
                    return location == null || location.projectKey() == null ? "" : location.projectKey();
                });

        // 조회 기반 웹훅 유지(lazy): 보드를 실제로 볼 때 웹훅이 없거나 만료 임박이면 (재)등록한다.
        // 비동기 fire-and-forget이라 응답을 막지 않고, 웹훅 비활성 시엔 즉시 no-op이다.
        webhookRegistry.registerFor(userId);

        return new BoardAccess(workspaceId, projectKey == null || projectKey.isEmpty() ? null : projectKey);
    }

    /** 접근 확인 결과. 위젯 캐시 키(workspaceId)와 활동 피드(projectKey)가 함께 필요하다. */
    public record BoardAccess(long workspaceId, String projectKey) {
    }
}
