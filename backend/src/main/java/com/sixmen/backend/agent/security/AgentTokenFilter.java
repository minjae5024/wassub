package com.sixmen.backend.agent.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sixmen.backend.global.response.ErrorResponse;
import com.sixmen.backend.workspace.repository.WorkspaceRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * EC2 에이전트가 호출하는 수집 API({@code POST /api/agents/metrics})만
 * {@code Authorization: Bearer <에이전트 토큰>}으로 검증한다.
 *
 * <p>JWT를 쓰지 않는 이유: EC2에는 로그인한 사용자가 없다. 대신 설치 시점에 심어둔
 * 워크스페이스 전용 토큰으로 신원을 판정하고, 확인된 워크스페이스 ID를 request
 * attribute로 넘긴다. <b>요청 body의 workspaceId는 신뢰하지 않는다</b> — 담게 하면
 * 토큰 소유자가 남의 워크스페이스에 데이터를 밀어넣을 수 있다.
 *
 * <p>{@code InternalApiKeyFilter}와 같은 이유로 {@link ObjectMapper}를 직접 든다 —
 * Filter 타입 빈은 {@code @WebMvcTest} 슬라이스에서도 스캔되는데 그 슬라이스에는
 * 일반 {@code @Component}가 없어 공용 빈을 주입받으면 무관한 컨트롤러 테스트의
 * 컨텍스트 로딩이 깨진다.
 *
 * <p>같은 이유로 {@link WorkspaceRepository}도 {@link ObjectProvider}로 <b>지연</b>
 * 조회한다. 생성자에서 직접 주입받으면 리포지토리가 없는 {@code @WebMvcTest}
 * 슬라이스에서 <i>No qualifying bean of type WorkspaceRepository</i>로 컨텍스트
 * 로딩이 깨진다 — 실제로 Mattermost 컨트롤러 테스트 9개가 이 이유로 실패했다.
 * 이 필터가 도는 경로는 {@code POST /api/agents/metrics} 하나뿐이므로, 그 경로를
 * 태우지 않는 슬라이스에서는 리포지토리가 없어도 문제가 없다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentTokenFilter extends OncePerRequestFilter {

    public static final String WORKSPACE_ID_ATTRIBUTE = "agentWorkspaceId";

    private static final String METRICS_PATH = "/api/agents/metrics";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ObjectProvider<WorkspaceRepository> workspaceRepositoryProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!isMetricsIngest(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        Optional<Long> workspaceId = resolveWorkspaceId(request.getHeader("Authorization"));
        if (workspaceId.isEmpty()) {
            // Why: 토큰 값 자체는 로그에 남기지 않는다. 평문 저장이므로 로그가 곧 유출 경로가 된다.
            log.warn("에이전트 토큰이 유효하지 않습니다: method={}, path={}",
                    request.getMethod(), request.getRequestURI());
            writeUnauthorized(request, response);
            return;
        }

        request.setAttribute(WORKSPACE_ID_ATTRIBUTE, workspaceId.get());
        filterChain.doFilter(request, response);
    }

    private boolean isMetricsIngest(HttpServletRequest request) {
        return HttpMethod.POST.matches(request.getMethod())
                && METRICS_PATH.equals(request.getRequestURI());
    }

    /**
     * 토큰을 워크스페이스로 해석한다.
     *
     * <p>DB에서 후보를 찾은 뒤 {@link MessageDigest#isEqual}로 다시 비교한다. 조회만
     * 하면 동등성 판정이 DB에 맡겨져(콜레이션·트레일링 스페이스 등) 의도와 달라질 수
     * 있고, 상수 시간 비교로 타이밍 공격 표면도 줄인다.
     */
    private Optional<Long> resolveWorkspaceId(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return Optional.empty();
        }
        String candidate = authorization.substring(BEARER_PREFIX.length()).trim();
        if (candidate.isEmpty()) {
            return Optional.empty();
        }
        WorkspaceRepository workspaceRepository = workspaceRepositoryProvider.getIfAvailable();
        if (workspaceRepository == null) {
            log.error("WorkspaceRepository를 사용할 수 없어 에이전트 요청을 거부합니다.");
            return Optional.empty();
        }
        return workspaceRepository.findByAgentToken(candidate)
                .filter(workspace -> MessageDigest.isEqual(
                        workspace.getAgentToken().getBytes(StandardCharsets.UTF_8),
                        candidate.getBytes(StandardCharsets.UTF_8)))
                .map(workspace -> workspace.getId());
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ErrorResponse body = ErrorResponse.of(
                HttpStatus.UNAUTHORIZED, "에이전트 토큰이 유효하지 않습니다.", request.getRequestURI());
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(body));
    }
}
