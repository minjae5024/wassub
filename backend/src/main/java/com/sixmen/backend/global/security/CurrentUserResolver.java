package com.sixmen.backend.global.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 현재 인증된 요청의 사용자 ID를 제공한다.
 *
 * <p>Spring SecurityContextHolder에서 인증 정보를 파싱하여 주입한다.
 */
@Slf4j
@Component
public class CurrentUserResolver {

    /**
     * @return 현재 인증된 사용자 ID
     * @throws IllegalStateException 인증 정보가 존재하지 않을 때
     */
    public Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new IllegalStateException("인증 정보가 존재하지 않습니다.");
        }

        Object principal = authentication.getPrincipal();
        if (principal instanceof Long id) {
            return id;
        }

        return parseLong(authentication.getName());
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("인증 사용자 ID가 올바르지 않습니다.");
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("인증 사용자 ID 파싱에 실패했습니다: " + value);
        }
    }
}
