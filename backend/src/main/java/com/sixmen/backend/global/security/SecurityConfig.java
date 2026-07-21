package com.sixmen.backend.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security 설정 (필터 체인 조립만 담당).
 *
 * <p>필터에서 발생하는 예외의 응답 처리는 {@link JsonAuthenticationEntryPoint},
 * {@link JsonAccessDeniedHandler}가 각각 담당한다.
 *
 * <p>MVP 단계에서는 세션을 끄지 않는다(ADR-0001). OAuth2 연동 흐름 동안만 세션이 필요하므로
 * {@link SessionCreationPolicy#IF_REQUIRED}를 유지한다. API 인가는 JWT로 판단하며, JWT 필터는
 * 별도 작업에서 추가한다.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JsonAuthenticationEntryPoint authenticationEntryPoint;
    private final JsonAccessDeniedHandler accessDeniedHandler;

    private static final String[] PUBLIC_PATHS = {
            "/health",
            "/actuator/health",
            "/actuator/info",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/h2-console/**",
            "/auth/**"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.disable()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        // OAuth2 로그인: provider(gitlab/jira/notion) 설정이 application.yml에 붙는 시점에
        // .oauth2Login(oauth -> oauth.defaultSuccessUrl("/auth/me", true))를 활성화한다. (ADR-0001)

        return http.build();
    }
}
