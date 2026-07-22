package com.sixmen.backend.global.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // ponytail: strength 기본(10). pepper/추가 해시 레이어는 향후 고도화 시 검토.
        return new BCryptPasswordEncoder();
    }
}
