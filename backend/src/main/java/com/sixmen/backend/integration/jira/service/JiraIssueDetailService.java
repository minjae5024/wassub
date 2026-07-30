package com.sixmen.backend.integration.jira.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.sixmen.backend.integration.jira.cache.SingleFlightCache;
import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.integration.jira.dto.JiraIssueDetailResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 선택 이슈 상세와 선행 작업.
 *
 * <p>선행 관계는 Jira Issue Link를 <b>읽기만</b> 한다. 링크 생성·삭제는 이번 범위가 아니다.
 *
 * <p>이슈 키는 경로로 받지만 <b>요청자 본인 토큰으로 조회</b>하므로, 볼 수 없는 이슈면 Jira가
 * 403/404를 돌려준다. 남의 이슈를 내부 ID로 조회하는 경로는 만들지 않는다.
 */
@Service
@RequiredArgsConstructor
public class JiraIssueDetailService {

    private static final Duration DETAIL_TTL = Duration.ofSeconds(45);

    /**
     * 링크의 상대 이슈에는 summary·status·priority가 함께 실려 온다. 덕분에 dependency 표시에
     * 추가 조회(bulk fetch)가 필요 없다.
     */
    private static final String DETAIL_FIELDS =
            "summary,status,assignee,priority,duedate,updated,issuelinks";

    private final JiraApiClient apiClient;
    private final SingleFlightCache cache;
    private final JiraWorkspaceConnectionService connectionService;

    public JiraIssueDetailResponse detail(Long userId, String issueKey) {
        long workspaceId = connectionService.resolveWorkspaceId(userId);
        return cache.loadWithStaleFallback(
                cacheKey(workspaceId, issueKey), DETAIL_TTL, new TypeReference<>() {
                },
                () -> JiraIssueDetailResponse.from(apiClient.issueDetail(userId, issueKey, DETAIL_FIELDS)));
    }

    /** 상태 변경 후 상세가 즉시 갱신되도록 캐시를 비운다. 상세는 팀 공유라 workspace 키로 비운다. */
    public void evict(long workspaceId, String issueKey) {
        cache.evict(cacheKey(workspaceId, issueKey));
    }

    static String cacheKey(long workspaceId, String issueKey) {
        // 이슈 상세는 팀 전원에게 동일하므로 workspace 단위로 공유 캐시한다.
        return "jira:detail:" + workspaceId + ":" + issueKey;
    }
}
