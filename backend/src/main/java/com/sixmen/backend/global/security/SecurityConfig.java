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
import com.sixmen.backend.integration.oauth.OAuthTokenProperties;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthFailureHandler;
import com.sixmen.backend.integration.gitlab.handler.GitLabOAuthSuccessHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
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
    private final GitLabOAuthSuccessHandler gitLabOAuthSuccessHandler;
    private final GitLabOAuthFailureHandler gitLabOAuthFailureHandler;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    private static final String[] PUBLIC_PATHS = {
            "/health",
            "/actuator/health",
            "/actuator/info",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/h2-console/**",
            "/auth/login",
            "/auth/signup",
            "/auth/refresh",
            "/api/mattermost/webhook/incoming/messages",
            "/api/mattermost/webhook/outgoing",
            "/api/mattermost/slash-command"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/notion/oauth/callback").permitAll()
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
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
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank())
                .toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Cache-Control"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}

