package com.sixmen.backend.workspace.service;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.ToolResourceType;
import java.util.Optional;

/**
 * 외부 도구 API 한 번을 호출하는 데 필요한 값 묶음.
 *
 * @param provider        어느 도구인지
 * @param instanceId      도구 인스턴스 (GitLab {@code lab.ssafy.com} / Jira {@code cloudId})
 * @param resourceType    {@code resourceId}가 무엇의 ID인지
 * @param resourceId      워크스페이스가 연결한 리소스 ID (GitLab 프로젝트 / Jira 보드 등)
 * @param accessToken     복호화된 워크스페이스 공용 토큰
 * @param callerProviderUserId 호출자를 그 도구가 부르는 ID. 아직 계정을 연결하지 않은
 *                             사용자는 비어 있다 — "내 것만" 필터를 쓰려면 존재를 확인해야 한다
 */
public record ToolCallContext(
        ToolProvider provider,
        String instanceId,
        ToolResourceType resourceType,
        String resourceId,
        String accessToken,
        Optional<String> callerProviderUserId
) {
}
