package com.sixmen.backend.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 내부 API 키가 <b>설정되지 않은</b> 환경에서의 동작을 고정한다.
 *
 * <p>키를 비워두면 {@code ""}와 {@code ""}가 같아져 <b>헤더 없는 요청이 인증을 통과</b>한다.
 * 실제로 로컬 {@code .env}의 {@code INTERNAL_AI_API_KEY}가 빈 값이었고, 기동 후 헤더 없이 호출한
 * credential 엔드포인트가 401이 아니라 404(=컨트롤러 도달)를 반환했다.
 *
 * <p>기존 통합 테스트는 "<b>틀린</b> 키 → 401"만 검증해 이 구멍을 놓쳤다.
 */
class InternalApiKeyFilterUnconfiguredKeyTest {

    private static final String CALLBACK_PATH = "/internal/ai-review/callbacks";

    private MockHttpServletResponse callWithoutHeader(String configuredKey) throws Exception {
        InternalApiKeyFilter filter = new InternalApiKeyFilter();
        ReflectionTestUtils.setField(filter, "internalApiKey", configuredKey);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", CALLBACK_PATH);
        request.setRequestURI(CALLBACK_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    @Test
    @DisplayName("doFilterInternal_키가 설정되지 않음_헤더 없는 요청을 통과시키지 않는다")
    void doFilterInternal_unconfiguredKey_doesNotAuthenticateMissingHeader() throws Exception {
        MockHttpServletResponse response = callWithoutHeader("");

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("doFilterInternal_키가 null_헤더 없는 요청을 통과시키지 않는다")
    void doFilterInternal_nullKey_doesNotAuthenticateMissingHeader() throws Exception {
        MockHttpServletResponse response = callWithoutHeader(null);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("doFilterInternal_키가 설정됨_일치하는 헤더는 통과시킨다")
    void doFilterInternal_configuredKey_allowsMatchingHeader() throws Exception {
        InternalApiKeyFilter filter = new InternalApiKeyFilter();
        ReflectionTestUtils.setField(filter, "internalApiKey", "real-key");

        MockHttpServletRequest request = new MockHttpServletRequest("POST", CALLBACK_PATH);
        request.setRequestURI(CALLBACK_PATH);
        request.addHeader("X-Internal-Api-Key", "real-key");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }
}
