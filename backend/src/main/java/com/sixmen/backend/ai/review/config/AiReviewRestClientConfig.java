package com.sixmen.backend.ai.review.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * FastAPI 작업 접수(①) 호출용 {@link RestClient}.
 *
 * <p>timeout을 3초로 짧게 잡는다 — FastAPI는 job을 DB에 넣고 즉시 {@code 202}만 돌려주며
 * 리뷰는 worker가 나중에 한다. 리뷰 시간을 Spring이 기다릴 이유가 없다.
 */
@Configuration
public class AiReviewRestClientConfig {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    @Bean
    public RestClient aiReviewRestClient(AiReviewProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory())
                .build();
    }

    private ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }
}
