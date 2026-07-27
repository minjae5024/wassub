package com.sixmen.backend.integration.jira.cache;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 캐시 직렬화 전용 {@link ObjectMapper}.
 *
 * <p>HTTP 응답용 매퍼를 재사용하지 않는다. 표현 계층 설정(필드 노출 정책, 네이밍 전략 등)이
 * 바뀌었을 때 <b>이미 Redis에 쌓여 있는 값을 읽지 못하게 되는</b> 것을 막기 위해서다.
 *
 * <p>Spring Boot 4는 {@code ObjectMapper} 빈을 자동으로 노출하지 않으므로 어차피 직접 만들어야
 * 한다.
 */
@Configuration
public class CacheSerializationConfig {

    @Bean
    public ObjectMapper cacheObjectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                // 캐시에 예전 모양의 값이 남아 있어도 읽기가 깨지지 않도록 한다.
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }
}
