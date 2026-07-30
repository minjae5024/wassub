package com.sixmen.backend.integration.jira.service;

import com.sixmen.backend.integration.jira.client.JiraApiClient;
import com.sixmen.backend.user.domain.User;
import com.sixmen.backend.user.repository.UserRepository;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 팀(workspace) 멤버의 Jira accountId를 해석한다.
 *
 * <p>팀 공유 토큰 모델에서는 {@code assignee = currentUser()}가 <b>연결한 사람</b>으로 해석돼
 * 모든 멤버의 "내 작업"이 같아진다. 이를 막으려고 각 멤버의 GitLab email(로그인 때 확보)로 Jira
 * accountId를 찾아 {@code assignee = "<accountId>"}로 질의한다.
 *
 * <p><b>지연 해석(lazy) + 캐시</b>: my-work 첫 호출 때 email→user-search로 해석하고 Redis에 캐시한다.
 * 연결·합류 순서와 무관하고, 안 보는 멤버는 해석하지 않는다. 실패(email 불일치·없음)하면 empty를
 * 돌려 호출측이 폴백하도록 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JiraMemberAccountResolver {

    private static final String KEY_PREFIX = "jira:accountId:";
    /** accountId는 거의 안 바뀐다. 유실돼도 재해석은 idempotent라 넉넉히 잡는다. */
    private static final Duration TTL = Duration.ofDays(7);

    private final JiraApiClient apiClient;
    private final UserRepository userRepository;
    private final StringRedisTemplate redisTemplate;

    /** 사용자 ∈ 1 workspace 전제라 userId 키로 충분하다. */
    public Optional<String> resolveAccountId(Long userId) {
        String cached = readCache(userId);
        if (cached != null) {
            return Optional.of(cached);
        }

        String email = userRepository.findById(userId).map(User::getEmail).orElse(null);
        if (email == null || email.isBlank()) {
            log.debug("email이 없어 Jira accountId를 해석할 수 없습니다. userId={}", userId);
            return Optional.empty();
        }

        Optional<String> accountId = apiClient.searchAccountId(userId, email);
        accountId.ifPresent(id -> writeCache(userId, id));
        if (accountId.isEmpty()) {
            log.debug("email로 Jira 사용자를 찾지 못했습니다(수동 매핑 필요). userId={}", userId);
        }
        return accountId;
    }

    private String readCache(Long userId) {
        try {
            return redisTemplate.opsForValue().get(KEY_PREFIX + userId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void writeCache(Long userId, String accountId) {
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + userId, accountId, TTL);
        } catch (RuntimeException e) {
            log.debug("accountId 캐시 저장 실패(무시). userId={}", userId);
        }
    }
}
