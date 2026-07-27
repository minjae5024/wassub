package com.sixmen.backend.integration.jira.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sixmen.backend.global.exception.BusinessException;
import com.sixmen.backend.integration.jira.client.JiraAuthClient;
import com.sixmen.backend.integration.jira.client.dto.JiraAccessibleResource;
import com.sixmen.backend.integration.jira.client.dto.JiraTokenResponse;
import com.sixmen.backend.integration.jira.config.JiraProperties;
import com.sixmen.backend.integration.jira.entity.JiraConnectionDetail;
import com.sixmen.backend.integration.jira.repository.JiraConnectionDetailRepository;
import com.sixmen.backend.integration.oauth.ExternalOAuthToken;
import com.sixmen.backend.integration.oauth.ExternalOAuthTokenRepository;
import com.sixmen.backend.integration.oauth.OAuthTokenCipher;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * A3·A4 — 동의 URL 생성과 콜백 처리.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JiraOAuthServiceTest {

    private static final Long USER_ID = 7L;

    // scopes에 줄바꿈·중복 공백을 섞어 정규화가 동작하는지 함께 확인한다 (yml의 >- 블록 재현).
    private static final JiraProperties PROPERTIES = new JiraProperties(
            "https://auth.atlassian.com",
            "https://api.atlassian.com",
            "test-client-id",
            "test-client-secret",
            "http://localhost:8080/api/jira/oauth/callback",
            "http://localhost:3000/dashboard",
            "http://localhost:3000/dashboard?jira=failed",
            "read:jira-work\n  read:sprint:jira-software\n  offline_access\n",
            null
    );

    @Mock
    private JiraAuthClient authClient;
    @Mock
    private JiraOAuthStateStore stateStore;
    @Mock
    private ExternalOAuthTokenRepository tokenRepository;
    @Mock
    private JiraConnectionDetailRepository detailRepository;
    @Mock
    private OAuthTokenCipher tokenCipher;

    private JiraOAuthService oauthService;

    @BeforeEach
    void setUp() {
        oauthService = new JiraOAuthService(
                PROPERTIES, authClient, stateStore, tokenRepository, detailRepository, tokenCipher);

        when(tokenCipher.encrypt(any())).thenAnswer(invocation -> {
            String plain = invocation.getArgument(0);
            return plain == null ? null : "enc:" + plain;
        });
    }

    private static String queryParam(String url, String name) {
        String raw = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst(name);
        return raw == null ? null : URLDecoder.decode(raw, StandardCharsets.UTF_8);
    }

    // --- A3. 동의 URL ---

    @Test
    @DisplayName("동의 URL에 필수 파라미터가 모두 담긴다")
    void buildsAuthorizeUrlWithRequiredParams() {
        when(stateStore.issue(USER_ID)).thenReturn("state-abc");

        String url = oauthService.buildAuthorizeUrl(USER_ID);

        assertThat(url).startsWith("https://auth.atlassian.com/authorize?");
        assertThat(queryParam(url, "audience")).isEqualTo("api.atlassian.com");
        assertThat(queryParam(url, "client_id")).isEqualTo("test-client-id");
        assertThat(queryParam(url, "redirect_uri"))
                .isEqualTo("http://localhost:8080/api/jira/oauth/callback");
        assertThat(queryParam(url, "state")).isEqualTo("state-abc");
        assertThat(queryParam(url, "response_type")).isEqualTo("code");
        assertThat(queryParam(url, "prompt")).isEqualTo("consent");
    }

    @Test
    @DisplayName("scope의 줄바꿈·중복 공백이 공백 1칸으로 정규화된다")
    void normalizesScopes() {
        when(stateStore.issue(USER_ID)).thenReturn("state-abc");

        String scope = queryParam(oauthService.buildAuthorizeUrl(USER_ID), "scope");

        assertThat(scope).isEqualTo("read:jira-work read:sprint:jira-software offline_access");
    }

    @Test
    @DisplayName("client secret은 동의 URL에 담기지 않는다")
    void doesNotLeakClientSecret() {
        when(stateStore.issue(USER_ID)).thenReturn("state-abc");

        assertThat(oauthService.buildAuthorizeUrl(USER_ID)).doesNotContain("test-client-secret");
    }

    // --- A4. 콜백 ---

    private void givenSuccessfulExchange() {
        when(authClient.exchangeCode("code-1"))
                .thenReturn(new JiraTokenResponse("access-1", "refresh-1", 3600L, null, "Bearer"));
        when(authClient.accessibleResources("access-1"))
                .thenReturn(List.of(new JiraAccessibleResource(
                        "cloud-1", "https://example.atlassian.net", "example", List.of("read:jira-work"))));
    }

    @Test
    @DisplayName("신규 연동은 토큰을 암호화해 공통 연동에, 사이트 정보를 Jira 상세에 저장한다")
    void savesNewConnectionWithEncryptedTokens() {
        when(stateStore.consume("state-abc")).thenReturn(USER_ID);
        givenSuccessfulExchange();
        when(tokenRepository.findByUserIdAndProvider(USER_ID, "JIRA")).thenReturn(Optional.empty());
        when(detailRepository.findByOwnerId(USER_ID)).thenReturn(Optional.empty());

        oauthService.handleCallback("code-1", "state-abc");

        // 공통 연동: 소유자·provider·토큰 (cloudId·siteUrl은 여기 없다)
        ArgumentCaptor<ExternalOAuthToken> connCaptor = ArgumentCaptor.forClass(ExternalOAuthToken.class);
        verify(tokenRepository).save(connCaptor.capture());
        ExternalOAuthToken saved = connCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getProvider()).isEqualTo("JIRA");
        assertThat(saved.getProviderId()).isNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getExpiresAt()).isAfter(Instant.now());
        // 평문이 그대로 저장되면 안 된다.
        assertThat(saved.getEncryptedAccessToken()).isEqualTo("enc:access-1").isNotEqualTo("access-1");
        assertThat(saved.getEncryptedRefreshToken()).isEqualTo("enc:refresh-1").isNotEqualTo("refresh-1");

        // Jira 상세: cloudId·siteUrl
        ArgumentCaptor<JiraConnectionDetail> detailCaptor = ArgumentCaptor.forClass(JiraConnectionDetail.class);
        verify(detailRepository).save(detailCaptor.capture());
        JiraConnectionDetail detail = detailCaptor.getValue();
        assertThat(detail.getOwnerId()).isEqualTo(USER_ID);
        assertThat(detail.getCloudId()).isEqualTo("cloud-1");
        assertThat(detail.getSiteUrl()).isEqualTo("https://example.atlassian.net");
    }

    @Test
    @DisplayName("이미 연동된 사용자는 행을 새로 만들지 않고 갱신한다")
    void updatesExistingConnectionInsteadOfInserting() {
        ExternalOAuthToken existing = ExternalOAuthToken.of(
                USER_ID, "JIRA", "old-account", "enc:old-access", "enc:old-refresh",
                "Bearer", "read:jira-work", Instant.now());
        JiraConnectionDetail existingDetail = JiraConnectionDetail.builder()
                .ownerId(USER_ID)
                .cloudId("old-cloud")
                .siteUrl("https://old.atlassian.net")
                .build();

        when(stateStore.consume("state-abc")).thenReturn(USER_ID);
        givenSuccessfulExchange();
        when(tokenRepository.findByUserIdAndProvider(USER_ID, "JIRA")).thenReturn(Optional.of(existing));
        when(detailRepository.findByOwnerId(USER_ID)).thenReturn(Optional.of(existingDetail));

        oauthService.handleCallback("code-1", "state-abc");

        verify(tokenRepository, never()).save(any());
        verify(detailRepository, never()).save(any());
        assertThat(existing.getEncryptedAccessToken()).isEqualTo("enc:access-1");
        assertThat(existing.getEncryptedRefreshToken()).isEqualTo("enc:refresh-1");
        assertThat(existingDetail.getCloudId()).isEqualTo("cloud-1");
        assertThat(existingDetail.getSiteUrl()).isEqualTo("https://example.atlassian.net");
    }

    @Test
    @DisplayName("유효하지 않은 state는 400으로 거부한다")
    void rejectsInvalidState() {
        when(stateStore.consume("bad-state")).thenReturn(null);

        assertThatThrownBy(() -> oauthService.handleCallback("code-1", "bad-state"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(authClient, never()).exchangeCode(any());
    }

    @Test
    @DisplayName("접근 가능한 Jira 사이트가 없으면 400으로 안내한다")
    void rejectsWhenNoAccessibleSite() {
        when(stateStore.consume("state-abc")).thenReturn(USER_ID);
        when(authClient.exchangeCode("code-1"))
                .thenReturn(new JiraTokenResponse("access-1", "refresh-1", 3600L, null, "Bearer"));
        when(authClient.accessibleResources("access-1")).thenReturn(List.of());

        assertThatThrownBy(() -> oauthService.handleCallback("code-1", "state-abc"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Jira 사이트");

        verify(tokenRepository, never()).save(any());
    }

}
