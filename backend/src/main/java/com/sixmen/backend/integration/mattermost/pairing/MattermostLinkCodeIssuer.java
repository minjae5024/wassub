package com.sixmen.backend.integration.mattermost.pairing;

import com.sixmen.backend.integration.mattermost.pairing.domain.MattermostPairingCode;
import com.sixmen.backend.integration.mattermost.pairing.repository.MattermostPairingCodeRepository;
import com.sixmen.backend.integration.mattermost.security.MattermostTokenHasher;
import java.security.SecureRandom;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@code mattermost_link_code}를 생성해 {@link MattermostPairingCode}로 발급한다. 사전 생성
 * 풀이 아니라 온디맨드 생성이다. 평문 코드는 서버에 남기지 않고 호출부가 응답으로 1회만
 * 보여준다 — 이 클래스는 해시만 저장하고 평문은 반환값으로만 존재한다.
 */
@Component
@RequiredArgsConstructor
public class MattermostLinkCodeIssuer {

    // Why: 192비트 SecureRandom이면 unique 제약 충돌은 사실상 발생하지 않는다. 별도 사전 생성
    // 풀이나 인코딩 규칙은 두지 않는다(코드가 채널에 노출된다는 전제 하에 규칙성은 추측
    // 가능성만 높인다).
    private static final int CODE_BYTES = 24;

    private final MattermostTokenHasher hasher;
    private final MattermostPairingCodeRepository repository;
    private final SecureRandom random = new SecureRandom();

    /**
     * 새 코드를 생성해 해시로 저장하고, 평문 코드를 반환한다. 평문은 여기서만 존재한다.
     * 사용자당 기존 행이 있으면 대체(재발급)하고, 없으면 새로 만든다.
     */
    public String issueFor(Long userId) {
        String code = generateCode();
        String hash = hasher.sha256Hex(code);
        MattermostPairingCode pairingCode = repository.findByUserId(userId)
                .map(existing -> {
                    existing.reissue(hash);
                    return existing;
                })
                .orElseGet(() -> MattermostPairingCode.issue(userId, hash));
        repository.save(pairingCode);
        return code;
    }

    private String generateCode() {
        byte[] bytes = new byte[CODE_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
