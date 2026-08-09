package com.sixmen.backend.integration.mattermost.pairing;

import com.sixmen.backend.global.exception.InvalidTokenException;
import com.sixmen.backend.integration.mattermost.pairing.domain.MattermostPairingCode;
import com.sixmen.backend.integration.mattermost.pairing.repository.MattermostPairingCodeRepository;
import com.sixmen.backend.integration.mattermost.security.MattermostTokenHasher;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import com.sixmen.backend.user.toolaccount.domain.ToolProvider;
import com.sixmen.backend.user.toolaccount.domain.UserToolAccount;
import com.sixmen.backend.user.toolaccount.repository.UserToolAccountRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Mattermost user_id ↔ 내부 User 매핑을 페어링 코드로 처리한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MattermostPairingService {

    // Why: Mattermost는 로그인 수단이나 별도 OAuth 연동이 없어 workspace_tool_connections를
    // 쓰지 않는다 — instance_id는 서비스 단일 인스턴스를 가리키는 고정값이다.
    public static final String INSTANCE_ID = "meeting.ssafy.com";

    private final UserRepository userRepository;
    private final UserToolAccountRepository accountRepository;
    private final MattermostPairingCodeRepository pairingCodeRepository;
    private final MattermostLinkCodeIssuer linkCodeIssuer;
    private final MattermostTokenHasher hasher;

    /**
     * 이슈 알림 설정 화면의 발급 버튼용. 호출할 때마다 새 코드를 발급하고 이전 코드는
     * 즉시 무효화된다 — 평문은 서버에 남기지 않으므로 이미 발급된 코드를 다시 보여줄 방법이
     * 없다. 화면을 새로고침할 때마다 이 API를 다시 부르면 안 된다 — 버튼 클릭 시에만
     * 호출해야 한다.
     */
    @Transactional
    public String regenerateLinkCode(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new InvalidTokenException();
        }
        return linkCodeIssuer.issueFor(userId);
    }

    /** 이미 페어링된 Mattermost user_id면 내부 User id를 반환한다. */
    public Optional<Long> findLinkedUserId(String mattermostUserId) {
        return accountRepository
                .findByProviderAndInstanceIdAndProviderUserId(ToolProvider.MATTERMOST, INSTANCE_ID, mattermostUserId)
                .map(UserToolAccount::getUserId);
    }

    /**
     * 최초 페어링: 코드가 일치하면 {@code UserToolAccount(MATTERMOST)}를 생성하고 코드를
     * 즉시 무효화한다(1회용). 일치하지 않으면 빈 값을 반환한다.
     */
    @Transactional
    public Optional<Long> pairByCode(String rawCode, String mattermostUserId, String mattermostUserName) {
        return pairingCodeRepository.findByCodeHash(hasher.sha256Hex(rawCode))
                .map(pairingCode -> {
                    User user = userRepository.findById(pairingCode.getUserId()).orElseThrow();
                    pairingCodeRepository.delete(pairingCode);
                    accountRepository.save(UserToolAccount.create(
                            user, ToolProvider.MATTERMOST, INSTANCE_ID, mattermostUserId,
                            mattermostUserName, null, null, null));
                    return user.getId();
                });
    }
}
