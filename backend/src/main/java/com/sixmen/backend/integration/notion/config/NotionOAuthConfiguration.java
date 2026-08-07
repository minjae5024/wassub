package com.sixmen.backend.integration.notion.config;

import com.sixmen.backend.integration.notion.client.NotionAuthorizationUrlFactory;
import com.sixmen.backend.integration.notion.client.NotionApiClient;
import com.sixmen.backend.integration.notion.client.NotionTokenClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.NotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.client.RestClientNotionApiClient;
import com.sixmen.backend.integration.notion.client.RestClientNotionTokenClient;
import com.sixmen.backend.integration.notion.client.RestClientNotionTokenRefreshClient;
import com.sixmen.backend.integration.notion.client.RestClientNotionTokenRevokeClient;
import com.sixmen.backend.integration.notion.domain.NotionOAuthAttemptFactory;
import com.sixmen.backend.integration.notion.domain.OAuthStateGenerator;
import com.sixmen.backend.integration.notion.domain.SecureRandomOAuthStateGenerator;
import com.sixmen.backend.integration.notion.security.AesGcmNotionOAuthAttemptCookieCodec;
import com.sixmen.backend.integration.notion.security.AesGcmNotionTokenCipher;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieCodec;
import com.sixmen.backend.integration.notion.security.NotionOAuthAttemptCookieRepository;
import com.sixmen.backend.integration.notion.security.NotionTokenCipher;
import com.sixmen.backend.integration.notion.service.NotionOAuthStartService;
import java.time.Clock;
import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/**
 * Notion OAuth 외부 설정을 Spring Bean으로 등록한다.
 *
 * 선택 이유:
 * 현재 애플리케이션에는 ConfigurationPropertiesScan이 없으므로 대상 설정 클래스를 명시적으로 등록한다.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
        NotionOAuthProperties.class,
        NotionTokenEncryptionProperties.class,
        NotionHttpClientProperties.class,
        NotionApiProperties.class
})
public class NotionOAuthConfiguration {

    /** OAuth 시도 생성과 만료 검증이 동일한 UTC 시간 기준을 사용하도록 Clock을 등록한다. */
    @Bean
    public Clock notionOAuthClock() {
        return Clock.systemUTC();
    }

    /** OAuth 시도마다 보안 난수 state를 생성하는 구현을 등록한다. */
    @Bean
    public OAuthStateGenerator notionOAuthStateGenerator() {
        return new SecureRandomOAuthStateGenerator();
    }

    /** 설정의 TTL과 허용 경로를 적용한 OAuth Attempt Factory를 등록한다. */
    @Bean
    public NotionOAuthAttemptFactory notionOAuthAttemptFactory(
            Clock notionOAuthClock,
            OAuthStateGenerator notionOAuthStateGenerator,
            NotionOAuthProperties properties
    ) {
        return new NotionOAuthAttemptFactory(
                notionOAuthClock,
                notionOAuthStateGenerator,
                properties.attemptTtl(),
                properties.allowedReturnPaths()
        );
    }

    /** 설정된 32바이트 Base64 키를 사용하는 OAuth Attempt Cookie Codec을 등록한다. */
    @Bean
    public NotionOAuthAttemptCookieCodec notionOAuthAttemptCookieCodec(NotionOAuthProperties properties) {
        return new AesGcmNotionOAuthAttemptCookieCodec(properties.cookieEncryptionKeyBase64());
    }

    /** OAuth 시도 쿠키와 다른 전용 키를 사용하는 token 암호화 경계를 등록한다. */
    @Bean
    public NotionTokenCipher notionTokenCipher(
            NotionTokenEncryptionProperties tokenEncryptionProperties,
            NotionOAuthProperties oauthProperties
    ) {
        return new AesGcmNotionTokenCipher(
                tokenEncryptionProperties.keyBase64(),
                oauthProperties.cookieEncryptionKeyBase64()
        );
    }

    /** callback 경로와 Secure 설정을 적용한 일회성 쿠키 저장소를 등록한다. */
    @Bean
    public NotionOAuthAttemptCookieRepository notionOAuthAttemptCookieRepository(
            NotionOAuthAttemptCookieCodec notionOAuthAttemptCookieCodec,
            Clock notionOAuthClock,
            NotionOAuthProperties properties
    ) {
        return new NotionOAuthAttemptCookieRepository(
                notionOAuthAttemptCookieCodec,
                notionOAuthClock,
                properties.cookieSecure(),
                properties.redirectUri().getPath()
        );
    }

    /** Notion 승인 endpoint와 공개 설정만 사용하는 승인 URL Factory를 등록한다. */
    @Bean
    public NotionAuthorizationUrlFactory notionAuthorizationUrlFactory(NotionOAuthProperties properties) {
        return new NotionAuthorizationUrlFactory(properties);
    }

    /** OAuth 시작 처리 순서를 조정하는 Service를 등록한다. */
    @Bean
    public NotionOAuthStartService notionOAuthStartService(
            NotionOAuthAttemptFactory notionOAuthAttemptFactory,
            NotionAuthorizationUrlFactory notionAuthorizationUrlFactory,
            NotionOAuthAttemptCookieRepository notionOAuthAttemptCookieRepository
    ) {
        return new NotionOAuthStartService(
                notionOAuthAttemptFactory,
                notionAuthorizationUrlFactory,
                notionOAuthAttemptCookieRepository
        );
    }

    /** 외부 공통 HTTP Builder가 없는 현재 프로젝트에서 Notion 전용 RestClient 생성 경계를 제공한다. */
    @Bean
    public RestClient.Builder notionRestClientBuilder(NotionHttpClientProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().requestFactory(requestFactory);
    }

    /**
     * Notion 전용 RestClient Builder와 OAuth 설정으로 token Client를 등록한다.
     * 승인 code 교환과 refresh 요청이 동일한 Notion 전용 timeout 정책을 공유한다.
     */
    @Bean
    public NotionTokenClient notionTokenClient(
            @Qualifier("notionRestClientBuilder") RestClient.Builder restClientBuilder,
            NotionOAuthProperties properties
    ) {
        return new RestClientNotionTokenClient(restClientBuilder.build(), properties);
    }

    /** 같은 timeout과 인증 설정을 사용하는 refresh token Client를 등록한다. */
    @Bean
    public NotionTokenRefreshClient notionTokenRefreshClient(
            @Qualifier("notionRestClientBuilder") RestClient.Builder restClientBuilder,
            NotionOAuthProperties properties
    ) {
        return new RestClientNotionTokenRefreshClient(restClientBuilder.build(), properties);
    }

    /** 연결 해제도 다른 Notion 호출과 같은 timeout 정책을 공유하도록 client를 등록한다. */
    @Bean
    public NotionTokenRevokeClient notionTokenRevokeClient(
            @Qualifier("notionRestClientBuilder") RestClient.Builder restClientBuilder,
            NotionOAuthProperties properties
    ) {
        return new RestClientNotionTokenRevokeClient(restClientBuilder.build(), properties);
    }

    /** OAuth token Client와 같은 timeout 정책 및 API version을 사용하는 resource API Client를 등록한다. */
    @Bean
    public NotionApiClient notionApiClient(
            @Qualifier("notionRestClientBuilder") RestClient.Builder restClientBuilder,
            NotionApiProperties apiProperties,
            NotionOAuthProperties oauthProperties
    ) {
        return new RestClientNotionApiClient(restClientBuilder.build(), apiProperties, oauthProperties);
    }
}
