package com.sixmen.backend.integration.gitlab.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class GitLabWebhookDeduplicatorTest {
    @Test
    void marksFirstDeliveryWithOneDayTtl() {
        StringRedisTemplate redis = Mockito.mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked") ValueOperations<String, String> values = Mockito.mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent("gitlab:webhook:delivery", "1", Duration.ofHours(24))).thenReturn(true);

        assertThat(new GitLabWebhookDeduplicator(redis).markFirst("delivery")).isTrue();
    }
}
