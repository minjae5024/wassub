package com.sixmen.backend.workspace.service;

import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.workspace.domain.ToolResourceType;
import java.util.Optional;

/**
 * 외부 도구 API(GitLab, Jira 등) 한 번을 호출하는 데 필요한 정보 묶음 (Value Object / Context DTO).
 *
 * @param provider             연동 도구 종류 (GITLAB, JIRA 등)
 * @param instanceId           도구 인스턴스 식별자 (GitLab lab.ssafy.com / Jira Cloud ID 등)
 * @param resourceType         연동된 리소스의 종류 (PROJECT, BOARD 등)
 * @param resourceId           연동된 리소스 ID (GitLab 프로젝트 ID / Jira 보드 ID 등)
 * @param accessToken          복호화된 워크스페이스 공용 Access Token
 * @param callerProviderUserId 호출한 사용자의 외부 도구 유저 ID (계정 미연동 시 Optional.empty())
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
