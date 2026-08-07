package com.sixmen.backend.workspace.service;

import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.domain.WorkspaceRole;
import com.sixmen.backend.workspace.domain.WorkspaceToolConnection;
import com.sixmen.backend.workspace.exception.ToolContextException;
import com.sixmen.backend.workspace.exception.ToolContextException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import com.sixmen.backend.workspace.repository.WorkspaceToolConnectionRepository;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 도구별 연동 코드가 공통으로 필요한 두 가지 변환을 한곳에서 처리한다.
 *
 * <p>1) {@code (userId, workspaceId, provider)} → 리소스 ID + 워크스페이스 공용 토큰
 * ({@link #resolve})<br>
 * 2) 도구 쪽 사용자 ID → 내부 {@code users.id} ({@link #resolveUserId}) — 웹훅 적재용
 *
 * <p>멤버십 검증·토큰 만료 확인·복호화가 이 경계 안에서 끝난다. 도구별로 각자 구현하면
 * 검증이 제각각 달라지므로 여기로 모은다.
 *
 * <p><b>GitLab은 이 서비스를 쓰지 않는다.</b> 기존 {@code WorkspaceGitLabContextService}가
 * PAT rotate·webhook 등 GitLab 전용 상태까지 다루고 있어 그대로 둔다
 * ([decisions-later.md] "도구 컨텍스트 조회 이원화" 참조).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkspaceToolContextService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceToolConnectionRepository connectionRepository;
    private final UserToolAccountRepository accountRepository;
    private final OAuthTokenCipher cipher;

    /**
     * 호출자가 워크스페이스 멤버인지 확인하고, 해당 도구의 리소스 및 복호화된 토큰 컨텍스트를 반환한다.
     *
     * @param userId      요청 사용자 ID
     * @param workspaceId 대상 워크스페이스 ID
     * @param provider    외부 도구 종류 (JIRA, NOTION 등)
     * @return 도구 API 호출용 컨텍스트 정보
     * @throws ToolContextException 워크스페이스가 없거나, 멤버가 아니거나, 연결·토큰이 없거나 만료된 경우
     */
    public ToolCallContext resolve(Long userId, Long workspaceId, ToolProvider provider) {
        if (!workspaceRepository.existsById(workspaceId)) {
            throw new ToolContextException(Reason.WORKSPACE_NOT_FOUND);
        }
        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new ToolContextException(Reason.NOT_MEMBER);
        }

        WorkspaceToolConnection connection = connectionRepository
                .findByWorkspaceIdAndProvider(workspaceId, provider)
                .orElseThrow(() -> new ToolContextException(Reason.TOOL_NOT_CONNECTED));
        // Why: 팀장이 연동한 워크스페이스 공용 토큰을 팀원 전원이 함께 쓴다(ADR-0007과 동일한 방식).
        // 팀원은 각자 재인증하지 않는다.
        if (connection.getEncryptedAccessToken() == null) {
            throw new ToolContextException(Reason.TOKEN_MISSING);
        }
        if (connection.isAccessTokenExpired(Instant.now())) {
            throw new ToolContextException(Reason.TOKEN_EXPIRED);
        }

        String accessToken;
        try {
            accessToken = cipher.decrypt(connection.getEncryptedAccessToken());
        } catch (RuntimeException exception) {
            log.warn("워크스페이스 도구 토큰 복호화 실패: workspaceId={}, provider={}", workspaceId, provider, exception);
            throw new ToolContextException(Reason.REAUTH_REQUIRED, exception);
        }

        return new ToolCallContext(
                provider,
                connection.getInstanceId(),
                connection.getResourceType(),
                connection.getExternalProjectId(),
                accessToken,
                callerProviderUserId(userId, provider, connection.getInstanceId())
        );
    }

    /**
     * 호출자가 워크스페이스 멤버인지만 확인한다.
     *
     * <p>{@link #resolve}와 달리 토큰을 해석하지 않는다. Jenkins처럼 자격증명을
     * {@code workspace_tool_connections}가 아닌 자체 테이블에 두는 도구가 쓴다.
     *
     * @throws ToolContextException 워크스페이스가 없거나 멤버가 아닌 경우
     */
    public void requireMember(Long userId, Long workspaceId) {
        if (!workspaceRepository.existsById(workspaceId)) {
            throw new ToolContextException(Reason.WORKSPACE_NOT_FOUND);
        }
        if (!memberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId)) {
            throw new ToolContextException(Reason.NOT_MEMBER);
        }
    }

    /**
     * 호출자가 워크스페이스 OWNER인지 확인한다.
     *
     * <p>Why: 워크스페이스 공용 자격증명을 등록·교체·해제하는 조작은 팀 전체에 영향을 주므로
     * 멤버 전원이 아니라 OWNER에게만 허용한다. GitLab PAT rotate와 같은 등급으로 본다
     * ({@code GitLabAccessTokenService}).
     *
     * @throws ToolContextException 워크스페이스가 없거나 OWNER가 아닌 경우
     */
    public void requireOwner(Long userId, Long workspaceId) {
        if (!workspaceRepository.existsById(workspaceId)) {
            throw new ToolContextException(Reason.WORKSPACE_NOT_FOUND);
        }
        boolean owner = memberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .map(member -> member.getRole() == WorkspaceRole.OWNER)
                .orElse(false);
        if (!owner) {
            throw new ToolContextException(Reason.NOT_OWNER);
        }
    }

    /**
     * 도구 쪽 사용자 ID를 내부 {@code users.id}로 되돌린다. 웹훅 페이로드를 적재할 때 쓴다.
     *
     * <p>아직 그 도구 계정을 연결하지 않은 사람이면 비어 있다. 호출부는 이벤트를 버리지 말고
     * {@code user_id}를 null로 적재한 뒤, 계정이 연결되면 채우는 편이 안전하다.
     */
    public Optional<Long> resolveUserId(ToolProvider provider, String instanceId, String providerUserId) {
        return accountRepository
                .findByProviderAndInstanceIdAndProviderUserId(provider, instanceId, providerUserId)
                .map(UserToolAccount::getUserId);
    }

    private Optional<String> callerProviderUserId(Long userId, ToolProvider provider, String instanceId) {
        return accountRepository.findByUserIdAndProviderAndInstanceId(userId, provider, instanceId)
                .map(UserToolAccount::getProviderUserId);
    }
}
