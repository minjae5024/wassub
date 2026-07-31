package com.sixmen.backend.ai.notice.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * ai 서버(Python/FastAPI) 호출용 {@link RestClient} 구성.
 *
 * <p>connect/read 3초로 짧게 잡는다 — FastAPI는 GMS 분석까지 마치지 않고 {@code BackgroundTasks}
 * 등록 완료만 응답하므로, GMS의 최대 15초 지연을 Spring이 기다릴 필요가 없다
 * (mattermost-webhook-confirmed-decisions.md §3-6).
 */
@Configuration
public class NoticeAiRestClientConfig {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    @Bean
    public RestClient noticeAiRestClient(NoticeAiProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory())
                .build();
    }

    private ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }
}
