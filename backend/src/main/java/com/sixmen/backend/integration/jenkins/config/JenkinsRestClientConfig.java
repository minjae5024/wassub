package com.sixmen.backend.integration.jenkins.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Jenkins 호출용 {@link RestClient} 구성. {@code JiraRestClientConfig}와 같은 이유로 자동 구성된
 * {@code RestClient.Builder}에 의존하지 않는다 — 기본 빌더는 타임아웃이 없어 응답이 없으면
 * 요청 스레드가 무기한 묶인다.
 *
 * <p><b>baseUrl을 설정하지 않는다.</b> Jenkins 주소는 워크스페이스마다 다르므로 호출부가
 * 매번 절대 URI를 만든다.
 *
 * <p><b>read timeout이 Jira(10초)보다 긴 이유</b>: 플러그인 설치가 Script Console에서
 * {@code uc.updateAllSites()}를 호출하는데, 실측에서 update center 응답만 4.5초가 걸렸다.
 * 전체 사이트 갱신과 플러그인 배포는 그보다 오래 걸릴 수 있어 여유를 둔다. 무한 대기를 막는 것이
 * 목적이므로 상한은 두되 짧게 잡지 않는다.
 */
@Configuration
public class JenkinsRestClientConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);

    @Bean
    public RestClient jenkinsRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                // Why: 리다이렉트를 따라가지 않는다. 사용자가 준 주소가 다른 호스트로 302를 주면
                // 우리 서버가 그 호스트로 자격증명을 들고 따라가는 SSRF 확대 경로가 된다.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return build(factory);
    }

    private RestClient build(ClientHttpRequestFactory factory) {
        return RestClient.builder().requestFactory(factory).build();
    }
}
