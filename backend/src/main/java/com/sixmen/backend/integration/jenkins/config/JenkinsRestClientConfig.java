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
 *
 * <p><b>빈이 둘인 이유</b>: 연동 setup은 플러그인을 설치하므로 조회·트리거와 예산이 다르다.
 * 2026-08-05 실측(Jenkins 2.541.3, LTS jdk17):
 *
 * <ul>
 *   <li>{@code notification} 하나를 {@code deploy(true).get()} 하는 데 <b>27.0초</b> — 의존성으로
 *       git·credentials-binding·mailer 등을 함께 받아 플러그인이 28개가 된다</li>
 *   <li>플러그인이 0개인 인스턴스에서 {@code credentials}·{@code plain-credentials}·
 *       {@code notification} 셋을 보장하면 <b>40.5초</b></li>
 *   <li>{@code updateAllSites()}는 0~3.2초 — Jenkins가 최근에 갱신했으면 즉시 끝난다</li>
 * </ul>
 *
 * <p>즉 30초 예산은 실측 소요와 사실상 같아서 연동이 확률적으로 실패한다(실측: 같은 조건에서
 * 26.0초 성공과 30.29초 타임아웃이 모두 관측됐다). 그래서 setup만 예산을 늘린다.
 *
 * <p><b>왜 55초인가</b>: 최악 실측 40.5초를 담으면서 배포 환경 nginx의 기본
 * {@code proxy_read_timeout}(60초) 안에 들어가는 값이다. 더 늘려도 nginx가 먼저 끊으므로
 * 의미가 없다. 조회·트리거는 드롭다운 호버마다 일어나므로 30초를 유지한다.
 */
@Configuration
public class JenkinsRestClientConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration SETUP_READ_TIMEOUT = Duration.ofSeconds(55);

    @Bean
    public RestClient jenkinsRestClient() {
        return build(requestFactory(READ_TIMEOUT));
    }

    /** 연동 setup 전용. 플러그인 설치를 기다리므로 read timeout이 길다. */
    @Bean
    public RestClient jenkinsSetupRestClient() {
        return build(requestFactory(SETUP_READ_TIMEOUT));
    }

    private ClientHttpRequestFactory requestFactory(Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                // Why: 리다이렉트를 따라가지 않는다. 사용자가 준 주소가 다른 호스트로 302를 주면
                // 우리 서버가 그 호스트로 자격증명을 들고 따라가는 SSRF 확대 경로가 된다.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    private RestClient build(ClientHttpRequestFactory factory) {
        return RestClient.builder().requestFactory(factory).build();
    }
}
