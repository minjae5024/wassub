package com.sixmen.backend.user.service;

import com.sixmen.backend.auth.service.AuthService;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException;
import com.sixmen.backend.workspace.exception.WorkspaceDeletionException.Reason;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import com.sixmen.backend.workspace.service.WorkspaceDeletionService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 시 사용자에 연결된 데이터와 민감 정보를 정리하는 서비스.
 *
 * <p>OWNER인 워크스페이스가 남아 있으면 탈퇴를 거부한다.
 * Why: 워크스페이스 PAT는 OWNER의 GitLab 권한으로 발급된 것이므로, OWNER가 사라지면
 * 남은 팀원이 정리할 수 없는 GitLab 자원이 방치된다. 워크스페이스를 먼저 삭제하게 하여
 * PAT/웹훅 회수를 보장한다.
 */
@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

    private final UserRepository userRepository;
    private final UserToolAccountRepository accountRepository;
    private final ExternalOAuthTokenRepository oauthTokenRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final WorkspaceDeletionService deletionService;
    private final StringRedisTemplate redis;

    /**
     * 사용자를 탈퇴 처리한다.
     *
     * @param userId 탈퇴할 사용자 ID
     * @throws WorkspaceDeletionException OWNER인 워크스페이스가 남아 있는 경우
     */
    @Transactional
    public void withdraw(Long userId) {
        List<Long> ownedWorkspaceIds = deletionService.ownedWorkspaceIds(userId);
        if (!ownedWorkspaceIds.isEmpty()) {
            throw new WorkspaceDeletionException(Reason.OWNED_WORKSPACE_EXISTS);
        }

        // Why: 후보 목록은 GitLab provider_user_id로 식별된다. 남겨두면 탈퇴 후 같은 GitLab
        // 계정으로 재가입할 때 이전 초대 상태가 되살아난다.
        for (UserToolAccount account : accountRepository.findAllByUserId(userId)) {
            candidateRepository.deleteAllByProviderAndProviderUserId(
                    account.getProvider(), account.getProviderUserId());
        }

        memberRepository.deleteAllByUserId(userId);
        accountRepository.deleteAllByUserId(userId);
        oauthTokenRepository.deleteAllByUserId(userId);
        redis.delete(AuthService.REFRESH_KEY_PREFIX + userId);
        userRepository.deleteById(userId);
    }
}
