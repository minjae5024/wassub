package com.sixmen.backend.global.security;

import com.sixmen.backend.global.response.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * AI 서버가 호출하는 내부 API({@code PATCH /api/ai/notices/{id}})만
 * {@code X-Internal-Api-Key} 헤더로 검증한다.
 *
 * <p>같은 경로를 프론트(GET, JWT)와 AI 서버(POST/PATCH, 내부 키)가 함께 쓰기 때문에
 * {@link SecurityConfig}의 {@code PUBLIC_PATHS}에 경로 문자열로 추가하지 않는다 — 그러면
 * 경로 전체가 인증 없이 열려 GET까지 뚫린다. 대신 메서드+경로를 여기서 직접 좁혀서 검사한다.
 *
 * <p>{@link SecurityErrorResponseSender}(공용 ObjectMapper 빈)를 재사용하지 않고 직접
 * {@link ObjectMapper}를 든다. Filter 타입 빈은 {@code @WebMvcTest} 슬라이스에서도 독립적으로
 * 스캔되는데, 그 슬라이스에는 일반 {@code @Component}(ObjectMapper 포함)가 없어 공용 빈을
 * 주입받으면 무관한 컨트롤러 슬라이스 테스트의 컨텍스트 로딩이 깨진다.
 */
@Slf4j
@Component
public class InternalApiKeyFilter extends OncePerRequestFilter {

    private static final String HEADER_NAME = "X-Internal-Api-Key";
    private static final Pattern APPLY_RESULT_PATH = Pattern.compile("^/api/ai/notices/[^/]+$");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Value("${app.internal-api-key}")
    private String internalApiKey;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (isInternalEndpoint(request) && !isValidKey(request.getHeader(HEADER_NAME))) {
            log.warn("Internal API key mismatch: method={}, path={}", request.getMethod(), request.getRequestURI());
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            ErrorResponse body = ErrorResponse.of(HttpStatus.UNAUTHORIZED, "내부 API 키가 유효하지 않습니다.", request.getRequestURI());
            response.getWriter().write(OBJECT_MAPPER.writeValueAsString(body));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isInternalEndpoint(HttpServletRequest request) {
        String path = request.getRequestURI();
        return HttpMethod.PATCH.matches(request.getMethod()) && APPLY_RESULT_PATH.matcher(path).matches();
    }

    private boolean isValidKey(String candidate) {
        byte[] expected = internalApiKey.getBytes(StandardCharsets.UTF_8);
        byte[] actual = (candidate == null ? "" : candidate).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }
}
