package com.sixmen.backend.integration.jira.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Jira 호출용 {@link RestClient} 구성.
 *
 * <p>자동 구성된 {@code RestClient.Builder}에 의존하지 않고 직접 만든다. 외부 호출은 타임아웃이
 * 반드시 필요한데(응답이 없으면 요청 스레드가 묶인다), 기본 빌더는 타임아웃이 없다.
 *
 * <p><b>URI 인코딩</b>: 기본 {@code EncodingMode.TEMPLATE_AND_VALUES}를 그대로 쓰고, 호출부는
 * {@code uriBuilder.queryParam()}에 <b>인코딩하지 않은 원본 JQL</b>을 넘긴다. 미리 인코딩한 값을
 * 넘기면 {@code %}가 {@code %25}로 이중 인코딩되어 Jira가
 * {@code 400 "% 은 예약된 JQL 글자"}를 반환한다.
 */
@Configuration
public class JiraRestClientConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    public RestClient jiraAuthRestClient(JiraProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.authBaseUrl())
                .requestFactory(requestFactory())
                .build();
    }

    /**
     * {@code https://api.atlassian.com} 기준. Jira REST 경로는
     * {@code /ex/jira/{cloudId}/rest/...} 형태로 호출부가 조립한다.
     */
    @Bean
    public RestClient jiraApiRestClient(JiraProperties properties) {
        return RestClient.builder()
                .baseUrl(properties.apiBaseUrl())
                .requestFactory(requestFactory())
                .build();
    }

    private ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }
}
