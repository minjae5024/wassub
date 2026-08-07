package com.sixmen.backend.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.sixmen.backend.agent.security.AgentTokenFilter;
import com.sixmen.backend.integration.oauth.OAuthTokenProperties;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Spring Security 설정 (필터 체인 조립만 담당).
 *
 * <p>필터에서 발생하는 예외의 응답 처리는 {@link JsonAuthenticationEntryPoint},
 * {@link JsonAccessDeniedHandler}가 각각 담당한다.
 *
 * <p>MVP 단계에서는 세션을 끄지 않는다(ADR-0001). OAuth2 연동 흐름 동안만 세션이 필요하므로
 * {@link SessionCreationPolicy#IF_REQUIRED}를 유지한다. API 인가는 JWT로 판단한다.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(OAuthTokenProperties.class)
@RequiredArgsConstructor
public class SecurityConfig {


    private final JsonAuthenticationEntryPoint authenticationEntryPoint;
    private final JsonAccessDeniedHandler accessDeniedHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final InternalApiKeyFilter internalApiKeyFilter;
    private final AgentTokenFilter agentTokenFilter;
    private final GitLabOAuthSuccessHandler gitLabOAuthSuccessHandler;
    private final GitLabOAuthFailureHandler gitLabOAuthFailureHandler;

    @Value("${app.cors.allowed-origins}")
    private List<String> allowedOrigins;

    /**
     * 외부(Jira)에서 들어오는 웹훅 <b>수신</b> 경로. 토큰으로 자체 검증한다.
     *
     * <p><b>{@code /**}가 아니라 {@code /*}이고, POST로 한정한다.</b> 예전에는
     * {@code /api/jira/webhooks/**}를 모든 메서드에 대해 열어 두었는데, 그 아래에 점검용 조회
     * 엔드포인트가 추가되자 <b>인증 없이 그대로 공개돼 버렸다.</b> 인가는 컨트롤러 클래스가 아니라
     * URL 경로로 판단하므로, 여는 범위는 실제 수신 엔드포인트 하나로 좁혀야 한다.
     *
     * <p>수신 엔드포인트는 {@code POST /api/jira/webhooks/{token}} 하나뿐이고, 토큰은 패딩 없는
     * Base64URL이라 슬래시가 없어 단일 세그먼트 {@code *}로 정확히 매칭된다.
     */
    private static final String WEBHOOK_RECEIVE_PATH = "/api/jira/webhooks/*";
    private static final String GITLAB_WEBHOOK_RECEIVE_PATH = "/api/gitlab/webhooks";

    /**
     * Jenkins Notification 플러그인에서 들어오는 빌드 이벤트 수신 경로.
     *
     * <p>Jira 웹훅과 동일하게 <b>POST + 경로 토큰</b> 방식이다. 마지막 세그먼트가
     * webhook_secret이며 {@code JenkinsWebhookService}가 DB 값과 비교한다. Notification
     * 플러그인이 커스텀 Authorization 헤더를 보낼 수 없어 헤더 검증은 불가능하다(ADR-0009).
     *
     * <p>와일드카드가 두 개지만 <b>세그먼트 수가 고정</b>이므로 {@code /connection}이나
     * {@code /jobs} 등 다른 하위 경로는 함께 열리지 않는다.
     */
    private static final String JENKINS_WEBHOOK_PATH = "/api/workspaces/*/jenkins/webhook/*";

    private static final String[] PUBLIC_PATHS = {
            "/api/health",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/h2-console/**",
            "/api/auth/refresh",
            "/api/auth/oauth/gitlab",
            "/api/auth/oauth/exchange",
            // /auth/** 로 묶지 않는다. logout은 인증이 필요한데 함께 열려버린다.
            "/api/jira/oauth/callback",
            "/api/mattermost/webhook/incoming/messages",
            "/api/mattermost/notices/receive",
            "/api/mattermost/slash-command"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> {
                    // ★ 순서 주의: 외부(Jira)에서 인증 없이 들어오는 경로를 먼저 연다.
                    // /api/** 를 인증 필수로 두면 웹훅도 함께 막혀 이벤트가 조용히 사라진다.
                    // 발신자 검증은 URL 경로의 토큰으로 한다(Jira 웹훅에는 서명 헤더가 없다).
                    // ★ 메서드(POST)와 경로 깊이(단일 세그먼트)를 함께 좁힌다 — 위 상수 주석 참고.
                    auth.requestMatchers(HttpMethod.POST, WEBHOOK_RECEIVE_PATH).permitAll();
                    auth.requestMatchers(HttpMethod.POST, JENKINS_WEBHOOK_PATH).permitAll();
                    auth.requestMatchers(HttpMethod.POST, GITLAB_WEBHOOK_RECEIVE_PATH).permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/notion/oauth/callback").permitAll();
                    // AI 서버가 내부 키(X-Internal-Api-Key)로 호출하는 엔드포인트. 같은 경로의
                    // GET은 프론트가 JWT로 호출하므로 PUBLIC_PATHS에 경로째로 추가하지 않고
                    // 메서드로만 좁힌다 — 검증 자체는 InternalApiKeyFilter가 한다.
                    auth.requestMatchers(HttpMethod.PATCH, "/api/ai/notices/*").permitAll();
                    // AI 리뷰 worker(FastAPI)가 내부 키로 호출한다. JWT 필터를 태우지 않되 검증은
                    // InternalApiKeyFilter가 한다 — 두 곳이 함께 있어야 동작한다.
                    auth.requestMatchers(HttpMethod.POST, "/internal/ai-review/jobs/*/gitlab-credential").permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/internal/ai-review/callbacks").permitAll();
                    // EC2 에이전트가 호출하는 경로. JWT가 아니라 에이전트 토큰으로 인증하며
                    // 검증은 AgentTokenFilter가 한다 — 두 곳이 함께 있어야 동작한다.
                    // 같은 /api/agents 아래의 다른 메서드가 열리지 않게 메서드+경로로 좁힌다.
                    auth.requestMatchers(HttpMethod.POST, "/api/agents/metrics").permitAll();
                    // 설치 스크립트/바이너리는 토큰을 받기 전 단계라 인증이 없다. 비밀이 아니며
                    // 실제 권한은 설치 시 주입되는 토큰에 있다.
                    auth.requestMatchers(HttpMethod.GET, "/api/agents/install.sh").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/api/agents/binary").permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/internal/jenkins-analysis/callbacks").permitAll();
                    auth.requestMatchers(PUBLIC_PATHS).permitAll();
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(internalApiKeyFilter, JwtAuthenticationFilter.class)
                .addFilterBefore(agentTokenFilter, JwtAuthenticationFilter.class)
                .oauth2Login(oauth -> oauth
                        .successHandler(gitLabOAuthSuccessHandler)
                        .failureHandler(gitLabOAuthFailureHandler))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        // allowedOrigins는 이미 List로 분리·정규화되어 들어온다(위 필드 주석 참고).
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of(
                "Authorization", "Content-Type", "Cache-Control", "Idempotency-Key"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}

