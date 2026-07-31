package com.sixmen.backend.integration.gitlab.webhook;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GitLabWebhookDeduplicator {
    private final StringRedisTemplate redisTemplate;

    public boolean markFirst(String deliveryKey) {
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(
                "gitlab:webhook:" + deliveryKey, "1", Duration.ofHours(24)));
    }
}
