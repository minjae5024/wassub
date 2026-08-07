package com.sixmen.backend.user.service;

import com.sixmen.backend.integration.mattermost.pairing.repository.MattermostPairingCodeRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.notion.page.repository.NotionPageFavoriteRepository;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberCandidateRepository;
import com.sixmen.backend.workspace.repository.WorkspaceMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 시 사용자에 종속된 행을 하나의 트랜잭션으로 삭제한다.
 *
 * <p>Why: {@link UserWithdrawalService}가 소유 워크스페이스 cascade 삭제에서 외부 API를 호출하므로
 * 탈퇴 전체를 트랜잭션으로 감싸면 외부 응답 대기 동안 DB 커넥션을 점유한다. 그래서 순수 DB 삭제만
 * 이 컴포넌트로 분리한다({@link com.sixmen.backend.workspace.service.WorkspaceDataEraser}와 같은 이유).
 */
@Component
@RequiredArgsConstructor
public class UserDataEraser {

    private final UserRepository userRepository;
    private final UserToolAccountRepository accountRepository;
    private final ExternalOAuthTokenRepository oauthTokenRepository;
    private final NotionPageFavoriteRepository favoriteRepository;
    private final WorkspaceMemberRepository memberRepository;
    private final WorkspaceMemberCandidateRepository candidateRepository;
    private final MattermostPairingCodeRepository pairingCodeRepository;

    /**
     * 사용자에 종속된 행을 삭제한다. 소유 워크스페이스는 호출 전에 이미 cascade 삭제된 상태다.
     *
     * @param userId 탈퇴할 사용자 ID
     */
    @Transactional
    public void erase(Long userId) {
        // Why: 후보 목록은 GitLab provider_user_id로 식별된다. 남겨두면 탈퇴 후 같은 GitLab
        // 계정으로 재가입할 때 이전 초대 상태가 되살아난다. 계정 행을 지우기 전에 먼저 읽는다.
        for (UserToolAccount account : accountRepository.findAllByUserId(userId)) {
            candidateRepository.deleteAllByProviderAndProviderUserId(
                    account.getProvider(), account.getProviderUserId());
        }

        favoriteRepository.deleteAllByUserId(userId);
        memberRepository.deleteAllByUserId(userId);
        accountRepository.deleteAllByUserId(userId);
        oauthTokenRepository.deleteAllByUserId(userId);
        pairingCodeRepository.deleteByUserId(userId);
        userRepository.deleteById(userId);
    }
}
