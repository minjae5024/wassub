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
    private static final Pattern CREDENTIAL_PATH =
            Pattern.compile("^/internal/ai-review/jobs/[^/]+/gitlab-credential$");
    // Why: jobType별로 콜백 경로가 갈린다(MR 리뷰 / Jenkins 분석). 인증은 방향(FastAPI→Spring)이
    // 같으므로 하나의 정규식으로 함께 검증한다. 새 경로를 여기 빠뜨리면 SecurityConfig에서
    // permitAll을 해줘도 검증 없이 열리거나, 반대로 JWT 필터에 막혀 401이 된다.
    private static final Pattern CALLBACK_PATH =
            Pattern.compile("^/internal/(ai-review|jenkins-analysis)/callbacks$");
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
        if (HttpMethod.PATCH.matches(request.getMethod())) {
            return APPLY_RESULT_PATH.matcher(path).matches();
        }
        // AI 리뷰 worker가 호출하는 두 경로. 방향은 FastAPI→Spring이라 INTERNAL_AI_API_KEY를 검증한다.
        if (HttpMethod.POST.matches(request.getMethod())) {
            return CREDENTIAL_PATH.matcher(path).matches() || CALLBACK_PATH.matcher(path).matches();
        }
        return false;
    }

    private boolean isValidKey(String candidate) {
        // Why: 키가 비어 있으면(환경변수 미설정) ""와 ""가 같아져 <b>헤더 없는 요청이 통과</b>한다.
        // 실측으로 확인했다 — 로컬 .env의 INTERNAL_AI_API_KEY가 빈 값일 때 헤더 없이 호출한
        // 내부 엔드포인트가 401이 아니라 컨트롤러까지 도달했다. 미설정은 '전부 거부'여야 한다.
        if (internalApiKey == null || internalApiKey.isBlank()) {
            log.error("내부 API 키가 설정되지 않았습니다. 내부 엔드포인트 요청을 모두 거부합니다.");
            return false;
        }
        byte[] expected = internalApiKey.getBytes(StandardCharsets.UTF_8);
        byte[] actual = (candidate == null ? "" : candidate).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }
}
